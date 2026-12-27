import asyncio
from types import SimpleNamespace

import pytest

from claimsai.eval import CLAIMS, cost_of, load, main, run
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


def test_a_gemini_run_needs_yes_and_a_gemini_key(monkeypatch, capsys):
    monkeypatch.delenv("GEMINI_API_KEY", raising=False)

    assert main(["--split", "tune", "--model", "gemini-3.8-flash"]) == 2
    assert "gemini-3.8-flash" in capsys.readouterr().out

    assert main(["--split", "tune", "--model", "gemini-3.8-flash", "--yes"]) == 1
    assert "GEMINI_API_KEY" in capsys.readouterr().out


def test_the_stand_in_can_be_scored_for_free(tmp_path, capsys):
    assert main(["--split", "held-out", "--model", "fake", "--out", str(tmp_path)]) == 0

    assert "| Verdict |" in capsys.readouterr().out
    assert len(list(tmp_path.glob("*-fake-held-out.*"))) == 2


def tokens(input_tokens, output_tokens, **more):
    return SimpleNamespace(input_tokens=input_tokens, output_tokens=output_tokens, **more)


def test_the_cost_of_a_call_is_priced_from_its_tokens():
    assert cost_of("claude-opus-5-6", tokens(1_000_000, 100_000, iterations=None)) == pytest.approx(4 + 2)


def test_the_cost_counts_a_declined_attempt_at_its_own_models_price():
    usage = tokens(1_000_000, 100_000, iterations=[
        tokens(1_000_000, 0, model="claude-opus-5-6"),
        tokens(1_000_000, 100_000, model="claude-opus-4-8")])

    assert cost_of("claude-opus-4-8", usage) == pytest.approx(4 + 5 + 2.5)


def test_the_cost_is_not_known_when_any_attempt_has_no_price():
    usage = tokens(10, 10, iterations=[tokens(10, 0, model="claude-nothing"),
                                       tokens(10, 10, model="claude-opus-4-8")])

    assert cost_of("claude-opus-4-8", usage) is None
