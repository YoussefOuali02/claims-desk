import asyncio

from claimsai.eval import CLAIMS, load, main, run
from claimsai.fake import FakeReader


def test_every_test_claim_goes_through_the_same_steps_as_the_service():
    cases = load(CLAIMS)

    outcomes = asyncio.run(run(cases, FakeReader()))

    assert [outcome.case for outcome in outcomes] == [case.name for case in cases]
    assert all(outcome.failure is None and outcome.result for outcome in outcomes)
    assert set(outcomes[0].names.values()) == {path.name for path in cases[0].files}


def test_a_paid_run_needs_yes(capsys):
    assert main(["--split", "tune"]) == 2

    assert "--yes" in capsys.readouterr().out


def test_the_stand_in_can_be_scored_for_free(tmp_path, capsys):
    assert main(["--split", "held-out", "--model", "fake", "--out", str(tmp_path)]) == 0

    assert "| Verdict |" in capsys.readouterr().out
    assert len(list(tmp_path.glob("*-fake-held-out.*"))) == 2
