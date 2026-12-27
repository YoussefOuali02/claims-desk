"""Takes requests off Kafka one at a time. A request is crossed off only after its answer is published."""

import asyncio
import logging

from aiokafka import AIOKafkaConsumer, AIOKafkaProducer

from claimsai.contract import ReadingRequest
from claimsai.pipeline import Pipeline

REQUESTED = "claim-reading.requested"
COMPLETED = "claim-reading.completed"
DEAD_LETTERS = "claim-reading.requested.dlt"

# Reading several files can take minutes; Kafka must not think the service has died meanwhile.
LONGEST_READING_MS = 15 * 60 * 1000

log = logging.getLogger(__name__)


class ReadingConsumer:
    def __init__(self, bootstrap: str, pipeline: Pipeline, group: str = "ai-service", retry_after: float = 5.0):
        self.bootstrap = bootstrap
        self.pipeline = pipeline
        self.group = group
        self.retry_after = retry_after
        self.connected = False

    async def healthy(self) -> bool:
        """Connected, and Kafka still answers: the library says nothing while it tries to get it back."""
        return self.connected and await _answers(self.bootstrap)

    async def run(self) -> None:
        """Runs until cancelled. After any trouble it starts again from the last request it crossed off."""
        while True:
            consumer = AIOKafkaConsumer(REQUESTED, bootstrap_servers=self.bootstrap, group_id=self.group,
                                        enable_auto_commit=False, auto_offset_reset="earliest",
                                        max_poll_interval_ms=LONGEST_READING_MS)
            producer = AIOKafkaProducer(bootstrap_servers=self.bootstrap)
            try:
                await producer.start()
                await consumer.start()
                self.connected = True
                async for message in consumer:
                    await self._handle(message, producer)
                    await consumer.commit()
            except Exception:
                log.exception("Kafka or the database is unavailable, trying again")
                await asyncio.sleep(self.retry_after)
            finally:
                self.connected = False
                await consumer.stop()
                await producer.stop()

    async def _handle(self, message, producer: AIOKafkaProducer) -> None:
        try:
            request = ReadingRequest.model_validate_json(message.value)
        except ValueError:
            log.error("Setting aside a message that is not a reading request, offset %s", message.offset)
            await producer.send_and_wait(DEAD_LETTERS, message.value, key=message.key)
            return
        answer = await self.pipeline.answer(request)
        await producer.send_and_wait(COMPLETED, answer.encode(), key=str(request.claim_id).encode())


async def _answers(bootstrap: str) -> bool:
    for address in bootstrap.split(","):
        host, _, port = address.strip().rpartition(":")
        try:
            _, writer = await asyncio.wait_for(asyncio.open_connection(host, int(port)), 2)
        except (OSError, TimeoutError):
            continue
        writer.close()
        return True
    return False
