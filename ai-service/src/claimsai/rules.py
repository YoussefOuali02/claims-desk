"""Comparisons between what was claimed and what the files show. Plain code, no model."""

from decimal import Decimal

from claimsai.contract import FileFacts, Flag, ReadingRequest

ROUNDING = Decimal("1.00")
QUOTE_NEEDED_ABOVE = Decimal("500.00")
REPORT_WITHIN_DAYS = 30


def flags(request: ReadingRequest, files: list[FileFacts]) -> list[Flag]:
    found: list[Flag] = []
    quotes = [file for file in files if file.kind == "REPAIR_QUOTE"]
    in_euros: list[Decimal] = []
    total_unread = False

    def flag(code: str, detail: str, file_id: int | None = None) -> None:
        found.append(Flag(code=code, detail=detail, file_id=file_id))

    for file in files:
        if file.kind == "UNREADABLE":
            flag("FILE_UNREADABLE", "This file could not be read", file.file_id)

    for quote in quotes:
        if quote.quote_total is None:
            total_unread = True
            flag("QUOTE_TOTAL_UNREADABLE", "The total of this quote could not be read", quote.file_id)
        if quote.quote_date is None:
            flag("QUOTE_UNDATED", "No date could be read on this quote", quote.file_id)
        elif quote.quote_date < request.incident_date:
            flag("QUOTE_BEFORE_INCIDENT",
                 f"Quote dated {quote.quote_date}, before the incident on {request.incident_date}", quote.file_id)
        if quote.currency is None:
            flag("QUOTE_NOT_EUR", "The quote does not say which currency it is in", quote.file_id)
        elif quote.currency.upper() != "EUR":
            flag("QUOTE_NOT_EUR", f"Quote is in {quote.currency.upper()}, not euros", quote.file_id)
        elif quote.quote_total is not None:
            in_euros.append(quote.quote_total)

    above = request.claimed_amount - sum(in_euros, Decimal("0"))
    if in_euros and not total_unread and above > ROUNDING:
        flag("AMOUNT_ABOVE_QUOTES", f"€{above:.2f} above the quotes")
    if not quotes and request.claimed_amount > QUOTE_NEEDED_ABOVE:
        flag("NO_QUOTE", f"No repair quote for a claim above €{QUOTE_NEEDED_ABOVE:.0f}")
    if not any(file.kind == "DAMAGE_PHOTO" and file.damage_type != "NONE" for file in files):
        flag("NO_DAMAGE_PHOTO", "No photo of the damage")
    days = (request.filed_on - request.incident_date).days
    if days > REPORT_WITHIN_DAYS:
        flag("REPORTED_LATE", f"Reported {days} days after the incident")
    return found
