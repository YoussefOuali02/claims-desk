"""One request in, one answer out: read the files, compare the facts, judge them."""

import asyncio
import logging

import psycopg

from claimsai import policy, rules
from claimsai.contract import Clause, FileFacts, ReadingCompleted, ReadingRequest, ReadingResult
from claimsai.reader import PermanentError, Reader, Refused, TransientError

log = logging.getLogger(__name__)

MAX_STARTS = 3


class Pipeline:
    def __init__(self, reader: Reader | None, store, files, attempts: int = 3, first_wait: float = 2.0,
                 wait=asyncio.sleep):
        self.reader = reader
        self.store = store
        self.files = files
        self.attempts = attempts
        self.first_wait = first_wait
        self.wait = wait

    async def answer(self, request: ReadingRequest) -> str:
        """The message to send back. A request seen before gets the same one, at no further cost."""
        stored = await self.store.result(request.request_id)
        if stored is not None:
            return stored
        payload = (await self._complete(request)).to_json()
        await self.store.save_result(request.request_id, payload)
        return payload

    async def _complete(self, request: ReadingRequest) -> ReadingCompleted:
        def completed(status, failure=None, result=None):
            return ReadingCompleted(request_id=request.request_id, claim_id=request.claim_id,
                                    reading=request.reading, status=status, failure=failure, result=result)

        if self.reader is None:
            return completed("OFF")
        # A file that makes the service die leaves no error to catch: the request just comes back after
        # the restart. Without this it would be read, and stop the service, for ever.
        if await self.store.start(request.request_id) > MAX_STARTS:
            return completed("FAILED", failure="The service stopped every time it read these files. "
                                               "Check them by hand.")
        for attempt in range(1, self.attempts + 1):
            try:
                return completed("DONE", result=await self._read(request))
            except TransientError as error:
                log.warning("Claim %s, attempt %s: %s", request.claim_id, attempt, error)
                if attempt < self.attempts:
                    await self.wait(self.first_wait * 2 ** (attempt - 1))
            except PermanentError as error:
                return completed("FAILED", failure=error.reason)
            except psycopg.Error:
                raise  # our own database is away: leave the request on the topic and come back to it
            except Exception:
                log.exception("Claim %s could not be read", request.claim_id)
                return completed("FAILED", failure="Something went wrong while reading. Try Read again.")
        return completed("FAILED", failure="The AI service could not be reached. Try Read again.")

    async def _read(self, request: ReadingRequest) -> ReadingResult:
        files = [await self._facts(request.claim_id, ref) for ref in request.files]
        found = rules.flags(request, files)
        judgement = await self.reader.judge(request, files, found)
        wording = policy.clauses().get(judgement.clause_number)
        if wording is None:
            raise PermanentError("The model named a clause that is not in the policy. Try Read again.")
        conflict = rules.conflict(judgement.verdict, judgement.clause_number)
        if conflict:
            found = [*found, conflict]
        return ReadingResult(verdict=judgement.verdict, reason=judgement.reason, ask=judgement.ask,
                             clause=Clause(number=judgement.clause_number, text=wording),
                             damage_type=judgement.damage_type, model=judgement.model or self.reader.model, files=files, flags=found)

    async def _facts(self, claim_id: int, ref) -> FileFacts:
        facts = await self.store.file_facts(ref.id, self.reader.name)
        if facts is None:
            data = await self.files.download(claim_id, ref.id)
            try:
                read = await self.reader.read_file(ref.name, ref.content_type, data)
            except Refused as error:
                # One file the model will not take must not cost the reading of the others. Not saved,
                # so that Read again tries it afresh.
                log.warning("Claim %s, file %s: %s", claim_id, ref.id, error.reason)
                return FileFacts(file_id=ref.id, kind="UNREADABLE",
                                 summary="The model service would not read this file. Look at it yourself.")
            facts = read.model_copy(update={"file_id": ref.id})
            await self.store.save_file_facts(ref.id, self.reader.name, facts)
        return facts
