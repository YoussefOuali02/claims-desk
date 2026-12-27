"""What the pipeline needs from whatever reads the files: the real model or the stand-in."""

from typing import Protocol

from claimsai.contract import DamageType, FileFacts, Flag, ReadingRequest, Verdict
from pydantic import BaseModel


class TransientError(Exception):
    """Worth trying again: something was busy or unreachable."""


class PermanentError(Exception):
    """Trying again will not help. The reason is shown to the handler."""

    def __init__(self, reason: str):
        super().__init__(reason)
        self.reason = reason


class Refused(PermanentError):
    """The model service would not take this one request. Another file of the same claim may still be read."""


class Judgement(BaseModel):
    verdict: Verdict
    clause_number: str
    reason: str
    ask: str | None
    damage_type: DamageType
    model: str | None = None
    """The model that answered, which a fallback can make different from the one asked."""


class Reader(Protocol):
    name: str
    """Changes whenever the facts read from a file could change, so that stored facts are read afresh."""
    model: str

    async def read_file(self, name: str, content_type: str, data: bytes) -> FileFacts: ...

    async def judge(self, request: ReadingRequest, files: list[FileFacts], flags: list[Flag]) -> Judgement: ...
