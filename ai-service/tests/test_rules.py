import pytest

from claimsai.rules import conflict, flags
from factories import photo, quote, request


def codes(found):
    return [flag.code for flag in found]


def test_a_claim_in_order_has_no_flags():
    assert flags(request(), [photo()]) == []


@pytest.mark.parametrize("claimed, expected", [("1501.00", []), ("1501.01", ["AMOUNT_ABOVE_QUOTES"])])
def test_claimed_amount_may_exceed_the_quotes_by_one_euro(claimed, expected):
    found = flags(request(claimedAmount=claimed), [photo(), quote("1000.00"), quote("500.00", file_id=3)])

    assert codes(found) == expected


def test_the_difference_is_named():
    found = flags(request(claimedAmount="1200.00"), [photo(), quote("850.00")])

    assert found[0].detail == "€350.00 above the quotes"


@pytest.mark.parametrize("day, expected", [("2026-03-09", ["QUOTE_BEFORE_INCIDENT"]), ("2026-03-10", [])])
def test_a_quote_cannot_be_older_than_the_incident(day, expected):
    found = flags(request(), [photo(), quote("400.00", quote_date=day)])

    assert codes(found) == expected
    assert [flag.file_id for flag in found] == ([2] if expected else [])


def test_a_quote_in_another_currency_is_flagged_and_not_added_up():
    found = flags(request(claimedAmount="900.00"),
                  [photo(), quote("500.00"), quote("400.00", file_id=3, currency="GBP")])

    assert codes(found) == ["QUOTE_NOT_EUR"]  # what the claim is above the quotes by is not known
    assert found[0].file_id == 3
    assert "GBP" in found[0].detail


def test_a_quote_without_a_currency_is_not_taken_to_be_euros():
    found = flags(request(), [photo(), quote("400.00", currency=None)])

    assert codes(found) == ["QUOTE_NOT_EUR"]


@pytest.mark.parametrize("others", [[], [quote("400.00", file_id=3)]])
def test_a_quote_whose_total_cannot_be_read_is_named_and_no_difference_is_claimed(others):
    found = flags(request(claimedAmount="900.00"), [photo(), quote(None), *others])

    assert codes(found) == ["QUOTE_TOTAL_UNREADABLE"]  # not "above the quotes": that is not known
    assert found[0].file_id == 2


def test_a_quote_without_a_date_is_named():
    found = flags(request(), [photo(), quote("400.00", quote_date=None)])

    assert codes(found) == ["QUOTE_UNDATED"]
    assert found[0].file_id == 2


@pytest.mark.parametrize("claimed, expected", [("500.00", []), ("500.01", ["NO_QUOTE"])])
def test_above_500_euros_a_quote_is_needed(claimed, expected):
    assert codes(flags(request(claimedAmount=claimed), [photo()])) == expected


def test_there_must_be_a_photo_of_the_damage():
    assert codes(flags(request(), [quote("400.00")])) == ["NO_DAMAGE_PHOTO"]


def test_a_picture_that_shows_no_damage_is_not_a_photo_of_the_damage():
    # Gemini called a photo of a cat a damage photo, and in the same answer said it showed no damage.
    assert codes(flags(request(), [photo(damage_type="NONE"), quote("400.00")])) == ["NO_DAMAGE_PHOTO"]


@pytest.mark.parametrize("filed_on, expected", [("2026-04-09", []), ("2026-04-10", ["REPORTED_LATE"])])
def test_reporting_takes_at_most_30_days(filed_on, expected):
    assert codes(flags(request(filedOn=filed_on), [photo()])) == expected


def test_an_unreadable_file_is_named():
    found = flags(request(), [photo(), photo(file_id=5, kind="UNREADABLE", summary="")])

    assert codes(found) == ["FILE_UNREADABLE"]
    assert found[0].file_id == 5


@pytest.mark.parametrize("currency", ["€", "euro", "Euros", " eur "])
def test_the_euro_is_known_however_it_is_written(currency):
    written = quote("400.00", currency=currency)

    assert written.currency == "EUR"
    assert flags(request(), [photo(), written]) == []


@pytest.mark.parametrize("verdict, clause, conflicts", [
    ("APPROVE", "3.1", True), ("APPROVE", "2.1", False), ("REJECT", "2.1", True), ("REJECT", "3.2", False),
    ("REJECT", "4.1", False), ("ASK_FOR_MORE", "3.1", False)])
def test_a_verdict_that_its_own_clause_contradicts_is_named(verdict, clause, conflicts):
    found = conflict(verdict, clause)

    assert (found is not None) == conflicts
    if found:
        assert found.code == "VERDICT_CLAUSE_CONFLICT" and clause in found.detail
