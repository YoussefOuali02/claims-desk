"""Reading with the model: one call for each file, then one call that judges the facts."""

import base64
import copy
import json
import logging
from datetime import date

import anthropic
from anthropic import transform_schema
from pydantic import BaseModel, ConfigDict

from claimsai import policy, prepare, prompts
from claimsai.contract import DamageType, FileFacts, Flag, Kind, ReadingRequest, Verdict
from claimsai.reader import Judgement, PermanentError, TransientError

log = logging.getLogger(__name__)


# The shapes the model must answer in. Every field is required, so none has a default.
class FileAnswer(BaseModel):
    model_config = ConfigDict(extra="forbid")

    kind: Kind
    damage_type: DamageType
    summary: str
    quote_total: float | None
    currency: str | None
    quote_date: date | None


class JudgeAnswer(BaseModel):
    model_config = ConfigDict(extra="forbid")

    verdict: Verdict
    clause_number: str
    reason: str
    ask: str | None
    damage_type: DamageType


class ClaudeReader:
    def __init__(self, client: anthropic.AsyncAnthropic, model: str, on_usage=None):
        self.client = client
        self.model = model
        self.name = f"{model}/{prompts.VERSION}"
        self.on_usage = on_usage
        """Told the model and token counts of every call. The evaluation run uses it to add up the cost."""

    async def read_file(self, name: str, content_type: str, data: bytes) -> FileFacts:
        # The file's name is not sent: it is text the customer chose, and it says nothing about the content.
        read, total = 1, 1
        try:
            if content_type == "application/pdf":
                data, read, total = prepare.pdf(data)
                block_type, media_type = "document", "application/pdf"
            else:
                data = prepare.image(data)
                block_type, media_type = "image", "image/jpeg"
        except prepare.Unreadable as error:
            log.info("A file could not be opened: %s", error)
            return FileFacts(kind="UNREADABLE", summary="The file could not be opened.")

        block = {"type": block_type, "source": {"type": "base64", "media_type": media_type,
                                                "data": base64.b64encode(data).decode()}}
        text, _ = await self._ask(prompts.FILE, [block, {"type": "text", "text": prompts.FILE_QUESTION}],
                                  transform_schema(FileAnswer), effort="low")
        answer = FileAnswer.model_validate_json(text)
        return FileFacts(kind=answer.kind, damage_type=answer.damage_type, summary=answer.summary,
                         quote_total=None if answer.quote_total is None else str(answer.quote_total),
                         currency=answer.currency, quote_date=answer.quote_date,
                         pages_read=read, pages_total=total)

    async def judge(self, request: ReadingRequest, files: list[FileFacts], flags: list[Flag]) -> Judgement:
        case = {
            "claim": request.model_dump(mode="json", by_alias=True,
                                        include={"incident_date", "filed_on", "claimed_amount", "description",
                                                 "messages"}),
            "files": [file.model_dump(mode="json", by_alias=True, exclude={"file_id"}) for file in files],
            "checks": [{"code": flag.code, "detail": flag.detail} for flag in flags],
        }
        schema = copy.deepcopy(transform_schema(JudgeAnswer))
        schema["properties"]["clause_number"]["enum"] = list(policy.clauses())
        text, model = await self._ask(prompts.JUDGE.format(policy=policy.text()),
                                      [{"type": "text", "text": json.dumps(case, ensure_ascii=False)}],
                                      schema, effort="medium")
        answer = JudgeAnswer.model_validate_json(text)
        if answer.clause_number not in policy.clauses():
            raise PermanentError("The model named a clause that is not in the policy. Try Read again.")
        return Judgement(**answer.model_dump(), model=model)

    async def _ask(self, system: str, content: list, schema: dict, effort: str) -> tuple[str, str]:
        """One call with a fixed answer shape. Returns the answer's text and the model that gave it."""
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
            raise PermanentError("The model declined to read this claim.")
        if response.stop_reason != "end_turn":
            raise PermanentError("The model did not give a usable answer. Try Read again.")
        return next(block.text for block in reversed(response.content) if block.type == "text"), response.model
