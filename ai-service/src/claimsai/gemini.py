"""Reading with Gemini, which has a free tier. On it Google may use and review what is sent: made-up data only."""

import logging

import httpx2
from google import genai
from google.genai import errors, types

from claimsai.model_reader import DECLINED, UNUSABLE, Attachment, ModelReader, refused_with
from claimsai.reader import PermanentError, Refused, TransientError

log = logging.getLogger(__name__)

# The library waits for ever unless told otherwise, and one stuck call would hold up every claim behind it.
TIMEOUT_MS = 60_000
# The free tier allows only a few calls a minute, so a "too many requests" answer is worth waiting out.
RETRIES = types.HttpRetryOptions(attempts=3, initial_delay=10, max_delay=60,
                                 http_status_codes=[429, 500, 502, 503, 504])
_DECLINES = {types.FinishReason.SAFETY, types.FinishReason.RECITATION, types.FinishReason.BLOCKLIST,
             types.FinishReason.PROHIBITED_CONTENT, types.FinishReason.SPII, types.FinishReason.IMAGE_SAFETY}


def client(key: str) -> genai.Client:
    # The key is passed by hand: left to itself the library prefers GOOGLE_API_KEY, which may be another account's.
    return genai.Client(api_key=key, vertexai=False,
                        http_options=types.HttpOptions(timeout=TIMEOUT_MS, retry_options=RETRIES))


class GeminiReader(ModelReader):
    def __init__(self, client: genai.Client, model: str):
        super().__init__(model)
        self.client = client

    async def _ask(self, system: str, question: str, schema: dict, effort: str,
                   attachment: Attachment | None = None) -> tuple[str, str]:
        parts = [types.Part.from_text(text=question)]
        if attachment:
            parts.insert(0, types.Part.from_bytes(data=attachment.data, mime_type=attachment.media_type))
        config = types.GenerateContentConfig(
            system_instruction=system,
            response_mime_type="application/json",
            response_json_schema=schema,
            thinking_config=types.ThinkingConfig(thinking_level=effort.upper()),
            max_output_tokens=16000,
        )
        try:
            response = await self.client.aio.models.generate_content(
                model=self.model, contents=[types.Content(role="user", parts=parts)], config=config)
        except errors.APIError as error:
            if error.code == 429 or error.code >= 500:
                raise TransientError(str(error)) from error
            # A wrong key comes back as a 400, not as a 401.
            if error.code in (401, 403) or "API key" in (error.message or ""):
                log.error("The model service rejected the API key: %s", error)
                raise PermanentError("The API key was not accepted.") from error
            log.error("The model service refused a request: %s", error)
            reason = refused_with(error.code, error.message)
            raise (Refused if error.code in (400, 413) else PermanentError)(reason) from error
        except httpx2.TransportError as error:
            raise TransientError(str(error)) from error

        if response.prompt_feedback and response.prompt_feedback.block_reason:
            raise Refused(DECLINED)
        finish = response.candidates[0].finish_reason if response.candidates else None
        if finish in _DECLINES:
            raise Refused(DECLINED)
        if finish != types.FinishReason.STOP or not response.text:
            raise PermanentError(UNUSABLE)
        return response.text, response.model_version or self.model
