import re

from claimsai import policy


def test_every_clause_has_a_unique_number():
    numbers = re.findall(r"^\*\*(\d+\.\d+) ", policy.text(), flags=re.MULTILINE)

    assert len(numbers) == len(set(numbers))
    assert list(policy.clauses()) == numbers


def test_the_clauses_the_design_names_are_there():
    clauses = policy.clauses()

    for number in ["2.1", "2.2", "2.3", "2.4", "2.5", "3.1", "3.2", "3.3", "4.1", "4.2", "4.3"]:
        assert number in clauses
    assert "30 days" in clauses["4.1"]
    assert "€500" in clauses["4.3"]


def test_a_clause_is_one_whole_sentence_or_more():
    for number, text in policy.clauses().items():
        assert text.endswith("."), number
        assert "**" not in text, number
