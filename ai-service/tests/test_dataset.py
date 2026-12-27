"""The test claims must agree with themselves before any model is measured against them."""

import json
from collections import Counter
from pathlib import Path

import pytest
from pypdf import PdfReader

from claimsai import policy, rules
from claimsai.contract import FileFacts
from claimsai.eval import CLAIMS, load

CASES = load(CLAIMS)


def test_there_are_twenty_claims_to_tune_on_and_ten_held_back():
    assert Counter(case.split for case in CASES) == {"tune": 20, "held-out": 10}


@pytest.mark.parametrize("split", ["tune", "held-out"])
def test_each_split_has_every_verdict(split):
    verdicts = {case.expected["verdict"] for case in CASES if case.split == split}

    assert verdicts == {"APPROVE", "REJECT", "ASK_FOR_MORE"}


def test_every_flag_appears_somewhere():
    codes = {code for case in CASES for code in case.expected["flags"]}

    assert codes == {"AMOUNT_ABOVE_QUOTES", "QUOTE_BEFORE_INCIDENT", "QUOTE_NOT_EUR", "NO_QUOTE",
                     "NO_DAMAGE_PHOTO", "REPORTED_LATE", "FILE_UNREADABLE"}


@pytest.mark.parametrize("case", CASES, ids=lambda case: case.name)
def test_the_expected_flags_follow_from_the_expected_facts(case):
    assert set(case.expected["files"]) == {path.name for path in case.files}
    assert all(path.is_file() for path in case.files)
    assert case.expected["clause"] in policy.clauses()
    facts = []
    for number, path in enumerate(case.files, start=1):
        expected = case.expected["files"][path.name]
        # A damage type is left out where two answers would be right. The photo still shows damage.
        unsaid = {"damageType": "OTHER"} if expected["kind"] == "DAMAGE_PHOTO" else {}
        facts.append(FileFacts.model_validate(unsaid | expected | {"fileId": number}))

    found = rules.flags(case.request({path: number for number, path in enumerate(case.files, start=1)}), facts)

    assert sorted(flag.code for flag in found) == sorted(case.expected["flags"])


def test_every_photo_is_credited():
    photos = Path(CLAIMS).parent / "photos"
    credits = (photos.parent / "ATTRIBUTION.md").read_text(encoding="utf-8")

    for photo in photos.iterdir():
        assert photo.name in credits, photo.name


def test_the_held_out_claims_use_no_photo_that_the_prompts_are_tuned_on():
    def photos(split):
        claims = (json.loads(path.read_text(encoding="utf-8")) for path in CLAIMS.glob("*/claim.json"))
        return {name for data in claims if data["split"] == split
                for name in data["files"] if name.startswith("../../photos/")}

    assert photos("tune") & photos("held-out") == set()


@pytest.mark.parametrize("case", [case for case in CASES
                                  if sum(path.suffix == ".pdf" for path in case.files) > 1],
                         ids=lambda case: case.name)
def test_two_quotes_on_one_claim_are_plainly_for_two_jobs(case):
    # With the same firm, number and work they read as two versions of one quote, and then they do not add up.
    quotes = [PdfReader(path).pages[0].extract_text().splitlines() for path in case.files if path.suffix == ".pdf"]

    for line, name in [(0, "firm"), (2, "quote number"), (4, "work")]:
        assert len({quote[line] for quote in quotes}) == len(quotes), name
