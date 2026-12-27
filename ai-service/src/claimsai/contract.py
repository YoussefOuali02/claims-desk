"""The messages shared with the claims service, and the facts read from one file."""

from datetime import date
from decimal import Decimal
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, PlainSerializer, field_validator
from pydantic.alias_generators import to_camel

Verdict = Literal["APPROVE", "REJECT", "ASK_FOR_MORE"]
Kind = Literal["DAMAGE_PHOTO", "REPAIR_QUOTE", "OTHER", "UNREADABLE"]
DamageType = Literal["WATER", "FIRE", "STORM", "THEFT", "GLASS", "OTHER", "NONE"]

# Exact in Python, a plain number in JSON.
Money = Annotated[Decimal, PlainSerializer(float, return_type=float, when_used="json")]


class Message(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True)


class Note(Message):
    """A note from the handler or an answer from the customer."""

    sender: str = Field(alias="from")
    text: str


class FileRef(Message):
    id: int
    name: str
    content_type: str


class ReadingRequest(Message):
    request_id: str
    claim_id: int
    reading: int
    incident_date: date
    filed_on: date
    claimed_amount: Money
    description: str
    messages: list[Note]
    files: list[FileRef]


class FileFacts(Message):
    file_id: int = 0
    kind: Kind
    damage_type: DamageType = "NONE"
    summary: str = ""
    quote_total: Money | None = None
    currency: str | None = None
    quote_date: date | None = None
    pages_read: int = 1
    pages_total: int = 1

    @field_validator("currency")
    @classmethod
    def one_name_for_the_euro(cls, currency: str | None) -> str | None:
        if currency is not None and currency.strip().upper() in ("€", "EUR", "EURO", "EUROS"):
            return "EUR"
        return currency


class Flag(Message):
    code: str
    detail: str
    file_id: int | None = None


class Clause(Message):
    number: str
    text: str


class ReadingResult(Message):
    verdict: Verdict
    reason: str
    ask: str | None
    clause: Clause
    damage_type: DamageType
    model: str
    files: list[FileFacts]
    flags: list[Flag]


class ReadingCompleted(Message):
    request_id: str
    claim_id: int
    reading: int
    status: Literal["DONE", "FAILED", "OFF"]
    failure: str | None = None
    result: ReadingResult | None = None

    def to_json(self) -> str:
        return self.model_dump_json(by_alias=True)
