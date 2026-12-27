import json

from claimsai.contract import ReadingCompleted, ReadingResult
from factories import quote, request


def test_the_request_the_claims_service_sends_is_understood():
    parsed = request(messages=[{"from": "handler", "text": "Send the quote."}])

    assert parsed.claim_id == 7
    assert parsed.messages[0].sender == "handler"
    assert parsed.files[0].content_type == "image/jpeg"


def test_the_answer_uses_the_contract_names_and_numbers():
    completed = ReadingCompleted(request_id="6f9c1a52-8a0e-4a43-9a9f-4f6e2a6c9d10", claim_id=7, reading=1,
                                 status="DONE",
                                 result=ReadingResult(verdict="APPROVE", reason="Fine.", ask=None,
                                                      clause={"number": "2.1", "text": "Water."},
                                                      damage_type="WATER", model="fake",
                                                      files=[quote("350.00")], flags=[]))

    sent = json.loads(completed.to_json())

    assert sent["requestId"] == "6f9c1a52-8a0e-4a43-9a9f-4f6e2a6c9d10"
    assert sent["failure"] is None
    assert sent["result"]["damageType"] == "WATER"
    assert sent["result"]["files"][0]["quoteTotal"] == 350.0
    assert sent["result"]["files"][0]["quoteDate"] == "2026-03-11"
    assert sent["result"]["files"][0]["pagesRead"] == 1
