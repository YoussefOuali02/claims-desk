from claimsai.score import Outcome, markdown, score

EXPECTED = {"verdict": "ASK_FOR_MORE", "clause": "4.3", "flags": ["NO_QUOTE"],
            "files": {"leak.jpg": {"kind": "DAMAGE_PHOTO", "damageType": "WATER"},
                      "quote.pdf": {"kind": "REPAIR_QUOTE", "quoteTotal": 850, "currency": "EUR"}}}


def result(verdict="ASK_FOR_MORE", clause="4.3", flags=("NO_QUOTE",), total=850.0):
    return {"verdict": verdict, "clause": {"number": clause, "text": "…"},
            "flags": [{"code": code} for code in flags],
            "files": [{"fileId": 1, "kind": "DAMAGE_PHOTO", "damageType": "WATER"},
                      {"fileId": 2, "kind": "REPAIR_QUOTE", "quoteTotal": total, "currency": "eur"}]}


def outcome(case, produced, failure=None):
    return Outcome(case=case, expected=EXPECTED, names={1: "leak.jpg", 2: "quote.pdf"}, result=produced,
                   failure=failure)


def test_a_right_answer_scores_everything():
    report = score([outcome("01", result())])

    assert report["verdict"] == {"right": 1, "of": 1}
    assert report["clause"] == {"right": 1, "of": 1}
    assert report["facts"]["quoteTotal"] == {"right": 1, "of": 1}
    assert report["facts"]["currency"] == {"right": 1, "of": 1}
    assert report["flags"] == {"caught": 1, "of": 1, "falseAlarms": 0}
    assert report["mismatches"] == []


def test_every_kind_of_mistake_is_counted_and_named():
    wrong = result(verdict="APPROVE", clause="2.1", flags=("REPORTED_LATE",), total=580.0)

    report = score([outcome("01", result()), outcome("02", wrong)])

    assert report["verdict"] == {"right": 1, "of": 2}
    assert report["clause"] == {"right": 1, "of": 2}
    assert report["facts"]["quoteTotal"] == {"right": 1, "of": 2}
    assert report["facts"]["kind"] == {"right": 4, "of": 4}
    assert report["flags"] == {"caught": 1, "of": 2, "falseAlarms": 1}
    assert report["mismatches"] == [
        "02: verdict APPROVE, expected ASK_FOR_MORE",
        "02: clause 2.1, expected 4.3",
        "02: quote.pdf quoteTotal 580.0, expected 850",
        "02: missed flag NO_QUOTE",
        "02: false alarm REPORTED_LATE",
    ]


def test_a_claim_that_could_not_be_read_counts_as_wrong():
    report = score([outcome("03", None, failure="The model declined to read this claim.")])

    assert report["failed"] == 1
    assert report["verdict"] == {"right": 0, "of": 1}
    assert report["facts"]["kind"] == {"right": 0, "of": 2}
    assert report["flags"]["caught"] == 0
    assert report["mismatches"] == ["03: failed: The model declined to read this claim."]


def test_the_table_names_the_model_and_the_cost():
    table = markdown(score([outcome("01", result())]), model="claude-opus-5-6", split="held-out",
                     day="2026-12-27", cost=1.234, seconds=65)

    assert "claude-opus-5-6" in table
    assert "held-out" in table
    assert "2026-12-27" in table
    assert "| Verdict | 1 of 1 |" in table
    assert "$1.23" in table


def test_the_table_gives_time_and_cost_per_claim():
    report = score([outcome("01", result()), outcome("02", result())])

    table = markdown(report, model="claude-opus-5-6", split="held-out", day="2026-12-27", cost=0.5, seconds=30)

    assert "30 s, 15.0 s per claim" in table
    assert "$0.50, $0.250 per claim" in table


def test_a_warning_about_the_suggestion_is_not_a_false_alarm():
    report = score([outcome("01", result(flags=("NO_QUOTE", "VERDICT_CLAUSE_CONFLICT")))])

    assert report["flags"]["falseAlarms"] == 0
