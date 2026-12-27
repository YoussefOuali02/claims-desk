"""The service from one end to the other: request on one topic, answer on the next."""

import asyncio
import json
import uuid
from contextlib import asynccontextmanager

import pytest
from aiokafka import AIOKafkaConsumer, AIOKafkaProducer

from claimsai.consumer import COMPLETED, DEAD_LETTERS, REQUESTED, ReadingConsumer
from claimsai.fake import FakeReader
from claimsai.pipeline import Pipeline
from claimsai.reader import PermanentError, Refused, TransientError
from claimsai.store import Store
from factories import request


class Files:
    """Stands in for the claims service's download address."""

    async def download(self, claim_id: int, file_id: int) -> bytes:
        return b"\xff\xd8\xff bytes of a file"


class CountingReader(FakeReader):
    def __init__(self, failures=()):
        self.name = f"counting-{uuid.uuid4()}"
        self.failures = list(failures)
        self.read: list[str] = []
        self.judged = 0

    async def read_file(self, name, content_type, data):
        self.read.append(name)
        if self.failures:
            raise self.failures.pop(0)
        return await super().read_file(name, content_type, data)

    async def judge(self, request, files, flags):
        self.judged += 1
        return await super().judge(request, files, flags)


def unique(**changes):
    """A request no other test has sent."""
    number = uuid.uuid4().int % 1_000_000_000
    values = {"requestId": str(uuid.uuid4()), "claimId": number,
              "files": [{"id": number, "name": "leak.jpg", "contentType": "image/jpeg"}]}
    values.update(changes)
    return request(**values)


@asynccontextmanager
async def running(kafka, database, reader, waits=None):
    store = Store(database)
    await store.prepare()
    recorded = [] if waits is None else waits

    async def wait(seconds):
        recorded.append(seconds)

    pipeline = Pipeline(reader, store, Files(), wait=wait)
    consumer = ReadingConsumer(kafka, pipeline, group=f"test-{uuid.uuid4()}")
    task = asyncio.create_task(consumer.run())
    producer = AIOKafkaProducer(bootstrap_servers=kafka)
    await producer.start()
    try:
        yield producer
    finally:
        await producer.stop()
        task.cancel()
        await asyncio.gather(task, return_exceptions=True)


async def send(producer, message):
    await producer.send_and_wait(REQUESTED, message.model_dump_json(by_alias=True).encode(),
                                 key=str(message.claim_id).encode())


async def answers(kafka, claim_id, expected, topic=COMPLETED):
    """The answers for one claim, waiting for the expected number and then a moment for any extra one."""
    consumer = AIOKafkaConsumer(topic, bootstrap_servers=kafka, auto_offset_reset="earliest")
    await consumer.start()
    found = []
    loop = asyncio.get_running_loop()
    deadline = loop.time() + 30
    try:
        while loop.time() < deadline:
            batches = await consumer.getmany(timeout_ms=500)
            for messages in batches.values():
                found += [m for m in messages if m.key == str(claim_id).encode()]
            if len(found) >= expected:
                extra = await consumer.getmany(timeout_ms=1000)
                for messages in extra.values():
                    found += [m for m in messages if m.key == str(claim_id).encode()]
                break
    finally:
        await consumer.stop()
    return [m.value for m in found]


def parsed(values):
    return [json.loads(value) for value in values]


def test_a_request_gets_one_completed_message(kafka, database):
    async def scenario():
        message = unique(claimedAmount="900.00")
        async with running(kafka, database, CountingReader()) as producer:
            await send(producer, message)
            [answer] = parsed(await answers(kafka, message.claim_id, 1))
        assert answer["requestId"] == message.request_id
        assert answer["status"] == "DONE"
        assert answer["result"]["verdict"] == "ASK_FOR_MORE"
        assert [flag["code"] for flag in answer["result"]["flags"]] == ["NO_QUOTE"]
        assert answer["result"]["files"][0]["fileId"] == message.files[0].id
        assert answer["result"]["clause"]["number"] == "4.3"
        assert answer["result"]["clause"]["text"].startswith("Quote for larger claims.")

    asyncio.run(scenario())


def test_a_redelivered_request_is_answered_without_reading_again(kafka, database):
    async def scenario():
        message = unique()
        reader = CountingReader()
        async with running(kafka, database, reader) as producer:
            await send(producer, message)
            await send(producer, message)
            first, second = parsed(await answers(kafka, message.claim_id, 2))
        assert first == second
        assert len(reader.read) == 1
        assert reader.judged == 1

    asyncio.run(scenario())


def test_a_file_is_read_once_across_two_readings(kafka, database):
    async def scenario():
        message = unique()
        again = message.model_copy(update={"request_id": str(uuid.uuid4()), "reading": 2})
        reader = CountingReader()
        async with running(kafka, database, reader) as producer:
            await send(producer, message)
            await send(producer, again)
            await answers(kafka, message.claim_id, 2)
        assert len(reader.read) == 1
        assert reader.judged == 2

    asyncio.run(scenario())


def test_a_passing_failure_is_tried_three_times_with_longer_waits(kafka, database):
    async def scenario():
        message = unique()
        reader = CountingReader([TransientError("busy")] * 3)
        waits = []
        async with running(kafka, database, reader, waits) as producer:
            await send(producer, message)
            [answer] = parsed(await answers(kafka, message.claim_id, 1))
        assert answer["status"] == "FAILED"
        assert answer["failure"] == "The AI service could not be reached. Try Read again."
        assert answer["result"] is None
        assert len(reader.read) == 3
        assert waits == [2.0, 4.0]

    asyncio.run(scenario())


def test_one_passing_failure_is_recovered_from(kafka, database):
    async def scenario():
        message = unique()
        async with running(kafka, database, CountingReader([TransientError("busy")])) as producer:
            await send(producer, message)
            [answer] = parsed(await answers(kafka, message.claim_id, 1))
        assert answer["status"] == "DONE"

    asyncio.run(scenario())


def test_a_lasting_failure_is_reported_at_once(kafka, database):
    async def scenario():
        message = unique()
        reader = CountingReader([PermanentError("The model declined to read this claim.")])
        async with running(kafka, database, reader) as producer:
            await send(producer, message)
            [answer] = parsed(await answers(kafka, message.claim_id, 1))
        assert answer["status"] == "FAILED"
        assert answer["failure"] == "The model declined to read this claim."
        assert len(reader.read) == 1

    asyncio.run(scenario())


def test_an_unexpected_error_does_not_stop_the_service(kafka, database):
    async def scenario():
        broken, fine = unique(), unique()
        async with running(kafka, database, CountingReader([ValueError("a bug")])) as producer:
            await send(producer, broken)
            await send(producer, fine)
            [first] = parsed(await answers(kafka, broken.claim_id, 1))
            [second] = parsed(await answers(kafka, fine.claim_id, 1))
        assert first["status"] == "FAILED"
        assert "a bug" not in first["failure"]
        assert second["status"] == "DONE"

    asyncio.run(scenario())


def test_a_message_that_makes_no_sense_is_set_aside(kafka, database):
    async def scenario():
        good = unique()
        key = str(uuid.uuid4().int % 1_000_000_000)
        async with running(kafka, database, CountingReader()) as producer:
            await producer.send_and_wait(REQUESTED, b"this is not a request", key=key.encode())
            await send(producer, good)
            [dead] = await answers(kafka, key, 1, topic=DEAD_LETTERS)
            [answer] = parsed(await answers(kafka, good.claim_id, 1))
        assert dead == b"this is not a request"
        assert answer["status"] == "DONE"

    asyncio.run(scenario())


def test_without_a_reader_the_answer_is_off(kafka, database):
    async def scenario():
        message = unique()
        async with running(kafka, database, None) as producer:
            await send(producer, message)
            [answer] = parsed(await answers(kafka, message.claim_id, 1))
        assert answer["status"] == "OFF"
        assert answer["result"] is None

    asyncio.run(scenario())


class Killed(BaseException):
    """Stands for the service dying in the middle of a request: nothing can catch it and answer."""


def test_a_request_that_keeps_stopping_the_service_is_given_up(database):
    async def scenario():
        store = Store(database)
        await store.prepare()
        message = unique()
        reader = CountingReader([Killed()] * 10)
        pipeline = Pipeline(reader, store, Files())
        for _ in range(3):
            with pytest.raises(Killed):
                await pipeline.answer(message)

        answer = json.loads(await pipeline.answer(message))

        assert answer["status"] == "FAILED"
        assert "stopped" in answer["failure"]
        assert len(reader.read) == 3

    asyncio.run(scenario())


def test_a_file_the_model_will_not_take_does_not_fail_the_whole_claim(database):
    async def scenario():
        store = Store(database)
        await store.prepare()
        first = uuid.uuid4().int % 1_000_000_000
        message = unique(files=[{"id": first, "name": "odd.pdf", "contentType": "application/pdf"},
                                {"id": first + 1, "name": "leak.jpg", "contentType": "image/jpeg"}])
        reader = CountingReader([Refused("The model service refused the request (error 400).")])
        pipeline = Pipeline(reader, store, Files())

        answer = json.loads(await pipeline.answer(message))

        assert answer["status"] == "DONE"
        odd, leak = answer["result"]["files"]
        assert (odd["kind"], leak["fileId"]) == ("UNREADABLE", first + 1)
        assert "would not read" in odd["summary"]
        assert "FILE_UNREADABLE" in [flag["code"] for flag in answer["result"]["flags"]]

        # A refusal is not remembered: asking again tries that file again.
        again = message.model_copy(update={"request_id": str(uuid.uuid4()), "reading": 2})
        await pipeline.answer(again)
        assert reader.read == ["odd.pdf", "leak.jpg", "odd.pdf"]

    asyncio.run(scenario())


def test_a_suggestion_its_own_clause_contradicts_carries_a_warning(database):
    class Contradicting(CountingReader):
        async def judge(self, request, files, flags):
            judgement = await super().judge(request, files, flags)
            return judgement.model_copy(update={"verdict": "APPROVE", "clause_number": "3.1"})

    async def scenario():
        store = Store(database)
        await store.prepare()

        answer = json.loads(await Pipeline(Contradicting(), store, Files()).answer(unique()))

        assert "VERDICT_CLAUSE_CONFLICT" in [flag["code"] for flag in answer["result"]["flags"]]

    asyncio.run(scenario())
