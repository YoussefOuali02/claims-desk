import asyncio

import httpx2
import pytest

from claimsai.claims_client import ClaimsClient
from claimsai.reader import PermanentError, TransientError


def client(handler) -> ClaimsClient:
    return ClaimsClient("http://claims", "secret-token", transport=httpx2.MockTransport(handler))


def download(handler) -> bytes:
    return asyncio.run(client(handler).download(7, 11))


def test_the_file_is_asked_for_with_the_token():
    seen = []

    def handler(request):
        seen.append(request)
        return httpx2.Response(200, content=b"bytes")

    assert download(handler) == b"bytes"
    assert str(seen[0].url) == "http://claims/internal/claims/7/files/11"
    assert seen[0].headers["Authorization"] == "Bearer secret-token"


@pytest.mark.parametrize("status, error", [(404, PermanentError), (401, PermanentError), (503, TransientError)])
def test_an_error_answer_says_whether_to_try_again(status, error):
    with pytest.raises(error):
        download(lambda request: httpx2.Response(status))


def test_an_unreachable_claims_service_is_tried_again():
    def handler(request):
        raise httpx2.ConnectError("refused")

    with pytest.raises(TransientError):
        download(handler)
