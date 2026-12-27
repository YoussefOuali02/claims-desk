"""Reading with Claude."""

import base64
import copy
import logging

import anthropic
from anthropic import transform_schema
from pydantic import BaseModel

from claimsai.model_reader import DECLINED, UNUSABLE, Attachment, ModelReader, refused_with
from claimsai.reader import PermanentError, Refused, TransientError

log = logging.getLogger(__name__)

# One call reads one file or judges one claim. Left to itself the library waits ten minutes, and every
# claim behind this one waits with it.
TIMEOUT_SECONDS = 120


def client() -> anthropic.AsyncAnthropic:
    # One retry here; the pipeline tries a claim again as well.
    return anthropic.AsyncAnthropic(timeout=TIMEOUT_SECONDS, max_retries=1)


class ClaudeReader(ModelReader):
    def __init__(self, client: anthropic.AsyncAnthropic, model: str, on_usage=None):
        super().__init__(model)
        self.client = client
        self.on_usage = on_usage
        """Told the model and token counts of every call. The evaluation run uses it to add up the cost."""

    def _shape(self, answer: type[BaseModel]) -> dict:
        return copy.deepcopy(transform_schema(answer))

    async def _ask(self, system: str, question: str, schema: dict, effort: str,
                   attachment: Attachment | None = None) -> tuple[str, str]:
        content = [{"type": "text", "text": question}]
        if attachment:
            content.insert(0, {"type": "document" if attachment.media_type == "application/pdf" else "image",
                               "source": {"type": "base64", "media_type": attachment.media_type,
                                          "data": base64.b64encode(attachment.data).decode()}})
        try:
            response = await self.client.beta.messages.create(
                model=self.model,
                max_tokens=16000,
                system=system,
                messages=[{"role": "user", "content": content}],
                output_config={"effort": effort, "format": {"type": "json_schema", "schema": schema}},
                # If a safety check declines the request, let the API try a fallback model.
                betas=["server-side-fallback-2026-07-01"],
                fallbacks="default",
            )
        except (anthropic.RateLimitError, anthropic.InternalServerError, anthropic.APIConnectionError) as error:
            raise TransientError(str(error)) from error
        except (anthropic.AuthenticationError, anthropic.PermissionDeniedError) as error:
            log.error("The model service rejected the API key: %s", error)
            raise PermanentError("The API key was not accepted.") from error
        except anthropic.APIStatusError as error:
            log.error("The model service refused a request: %s", error)
            # A request it cannot take, as opposed to a wrong model name and the like.
            unfit = isinstance(error, (anthropic.BadRequestError, anthropic.ContentTooLargeError))
            body = error.body if isinstance(error.body, dict) else {}
            reason = refused_with(error.status_code, body.get("error", {}).get("message"))
            raise (Refused if unfit else PermanentError)(reason) from error

        if self.on_usage:
            self.on_usage(response.model, response.usage)
        if response.stop_reason == "refusal":
            raise Refused(DECLINED)
        if response.stop_reason != "end_turn":
            raise PermanentError(UNUSABLE)
        return next(block.text for block in reversed(response.content) if block.type == "text"), response.model
