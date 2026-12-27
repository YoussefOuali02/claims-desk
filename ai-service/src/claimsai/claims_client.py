"""Downloads a claim's files from the claims service, which alone holds them."""

import httpx2

from claimsai.reader import PermanentError, TransientError


class ClaimsClient:
    def __init__(self, base_url: str, token: str, transport: httpx2.AsyncBaseTransport | None = None):
        self.base_url = base_url
        self.token = token
        self.transport = transport

    async def download(self, claim_id: int, file_id: int) -> bytes:
        try:
            async with httpx2.AsyncClient(base_url=self.base_url, transport=self.transport, timeout=30) as http:
                response = await http.get(f"/internal/claims/{claim_id}/files/{file_id}",
                                          headers={"Authorization": f"Bearer {self.token}"})
        except httpx2.TransportError as error:
            raise TransientError(f"the claims service did not answer: {error}") from error
        if response.status_code == 200:
            return response.content
        if response.status_code >= 500:
            raise TransientError(f"the claims service answered {response.status_code}")
        raise PermanentError("The AI service was not given one of the files.")
