"""Reading with Claude."""

import base64
import copy
import logging

import anthropic
from anthropic import transform_schema
from pydantic import BaseModel

from claimsai.model_reader import DECLINED, UNUSABLE, Attachment, ModelReader
from claimsai.reader import PermanentError, TransientError

log = logging.getLogger(__name__)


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
            raise PermanentError(f"The model service refused the request (error {error.status_code}).") from error

        if self.on_usage:
            self.on_usage(response.model, response.usage)
        if response.stop_reason == "refusal":
            raise PermanentError(DECLINED)
        if response.stop_reason != "end_turn":
            raise PermanentError(UNUSABLE)
        return next(block.text for block in reversed(response.content) if block.type == "text"), response.model
