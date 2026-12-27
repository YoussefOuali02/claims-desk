"""The service: a Kafka consumer, with one web address to say that it is alive."""

import asyncio
import logging
import os
from contextlib import asynccontextmanager

from fastapi import FastAPI, Response

from claimsai import claude, gemini
from claimsai.claims_client import ClaimsClient
from claimsai.config import Settings
from claimsai.consumer import ReadingConsumer
from claimsai.fake import FakeReader
from claimsai.pipeline import Pipeline
from claimsai.store import Store

log = logging.getLogger(__name__)


def reader_for(settings: Settings):
    if settings.mode == "claude":
        return claude.ClaudeReader(claude.client(), settings.model)
    if settings.mode == "gemini":
        return gemini.GeminiReader(gemini.client(settings.gemini_key), settings.model)
    if settings.mode == "fake":
        return FakeReader()
    return None


def create_app(settings: Settings) -> FastAPI:
    store = Store(settings.database)
    pipeline = Pipeline(reader_for(settings), store,
                        ClaimsClient(settings.claims_url, settings.service_token))
    consumer = ReadingConsumer(settings.kafka, pipeline)

    async def work() -> None:
        while True:
            try:
                await store.prepare()
                break
            except Exception as error:
                log.warning("The database is not ready: %s", error)
                await asyncio.sleep(2)
        log.info("Reading claims in mode %s", settings.mode)
        await consumer.run()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        task = asyncio.create_task(work())
        yield
        task.cancel()
        await asyncio.gather(task, return_exceptions=True)

    app = FastAPI(lifespan=lifespan)

    @app.get("/health")
    async def health(response: Response):
        connected = await consumer.healthy()
        if not connected:
            response.status_code = 503
        return {"mode": settings.mode, "connected": connected}

    return app


logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
app = create_app(Settings.from_environment(os.environ))
