"""Builders for the objects the tests need, with sensible defaults."""

from claimsai.contract import FileFacts, ReadingRequest


def request(**changes) -> ReadingRequest:
    values = {
        "requestId": "6f9c1a52-8a0e-4a43-9a9f-4f6e2a6c9d10",
        "claimId": 7,
        "reading": 1,
        "incidentDate": "2026-03-10",
        "filedOn": "2026-03-12",
        "claimedAmount": "400.00",
        "description": "A pipe under the sink burst and soaked the cabinet.",
        "messages": [],
        "files": [{"id": 1, "name": "leak.jpg", "contentType": "image/jpeg"}],
    }
    values.update(changes)
    return ReadingRequest.model_validate(values)


def photo(file_id=1, **changes) -> FileFacts:
    values = {"file_id": file_id, "kind": "DAMAGE_PHOTO", "damage_type": "WATER", "summary": "A wet cabinet."}
    values.update(changes)
    return FileFacts.model_validate(values)


def quote(total, file_id=2, **changes) -> FileFacts:
    values = {"file_id": file_id, "kind": "REPAIR_QUOTE", "damage_type": "WATER", "summary": "A plumber's quote.",
              "quote_total": total, "currency": "EUR", "quote_date": "2026-03-11"}
    values.update(changes)
    return FileFacts.model_validate(values)
