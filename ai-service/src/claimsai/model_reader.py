"""What every model-backed reader does: one call for each file, then one call that judges the facts.

A subclass only says how to put one question to its model.
"""

import json
import logging
from dataclasses import dataclass
from datetime import date

from pydantic import BaseModel, ConfigDict, ValidationError

from claimsai import policy, prepare, prompts
from claimsai.contract import DamageType, FileFacts, Flag, Kind, ReadingRequest, Verdict
from claimsai.reader import Judgement, PermanentError

log = logging.getLogger(__name__)

DECLINED = "The model declined to read this claim."
UNUSABLE = "The model did not give a usable answer. Try Read again."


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


def refused_with(status: int, message: str | None) -> str:
    """What the handler is shown when the model service turns a request down, with its own explanation."""
    why = f": {message[:200].rstrip('. ')}" if message else ""
    return f"The model service refused the request (error {status}){why}."


@dataclass
class Attachment:
    media_type: str
    data: bytes


class ModelReader:
    def __init__(self, model: str):
        self.model = model
        self.name = f"{model}/{prompts.VERSION}"

    async def read_file(self, name: str, content_type: str, data: bytes) -> FileFacts:
        # The file's name is not sent: it is text the customer chose, and it says nothing about the content.
        read, total = 1, 1
        try:
            if content_type == "application/pdf":
                data, read, total = prepare.pdf(data)
                attachment = Attachment("application/pdf", data)
            else:
                attachment = Attachment("image/jpeg", prepare.image(data))
        except prepare.Unreadable as error:
            log.info("A file could not be opened: %s", error)
            return FileFacts(kind="UNREADABLE", summary="The file could not be opened.")

        text, _ = await self._ask(prompts.FILE, prompts.FILE_QUESTION, self._shape(FileAnswer),
                                  effort="low", attachment=attachment)
        answer = _parse(FileAnswer, text)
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
        schema = self._shape(JudgeAnswer)
        schema["properties"]["clause_number"]["enum"] = list(policy.clauses())
        text, model = await self._ask(prompts.JUDGE.format(policy=policy.text()),
                                      json.dumps(case, ensure_ascii=False), schema, effort="medium")
        answer = _parse(JudgeAnswer, text)
        if answer.clause_number not in policy.clauses():
            raise PermanentError("The model named a clause that is not in the policy. Try Read again.")
        return Judgement(**answer.model_dump(), model=model)

    def _shape(self, answer: type[BaseModel]) -> dict:
        """The answer's JSON schema, as this model's service accepts it. A copy that may be changed."""
        return answer.model_json_schema()

    async def _ask(self, system: str, question: str, schema: dict, effort: str,
                   attachment: Attachment | None = None) -> tuple[str, str]:
        """One call with a fixed answer shape. Returns the answer's text and the model that gave it."""
        raise NotImplementedError


def _parse(answer: type[BaseModel], text: str):
    try:
        return answer.model_validate_json(text)
    except ValidationError as error:
        log.warning("The model's answer did not have the asked shape: %s", error)
        raise PermanentError(UNUSABLE) from error
