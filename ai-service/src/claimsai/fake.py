"""A stand-in that uses no model, for tests, continuous integration and trying the app without a key."""

from claimsai.contract import FileFacts, Flag, ReadingRequest
from claimsai.reader import Judgement

SAMPLE = "Sample reading: no AI was used."


class FakeReader:
    name = "fake"
    model = "fake"

    async def read_file(self, name: str, content_type: str, data: bytes) -> FileFacts:
        if content_type == "application/pdf":
            return FileFacts(kind="REPAIR_QUOTE", damage_type="OTHER", summary="Sample: a repair quote.")
        return FileFacts(kind="DAMAGE_PHOTO", damage_type="OTHER", summary="Sample: a photo of damage.")

    async def judge(self, request: ReadingRequest, files: list[FileFacts], flags: list[Flag]) -> Judgement:
        if flags:
            return Judgement(verdict="ASK_FOR_MORE", clause_number="4.3", reason=SAMPLE,
                             ask="What the flags below say is missing.", damage_type="OTHER")
        return Judgement(verdict="APPROVE", clause_number="2.1", reason=SAMPLE, ask=None, damage_type="OTHER")
