import asyncio
import socket
import time

import pytest
from fastapi.testclient import TestClient

from claimsai.app import create_app, reader_for
from claimsai.config import Settings
from claimsai.consumer import ReadingConsumer


def test_health_is_not_ok_before_kafka_and_the_database_are_up():
    settings = Settings.from_environment({"KAFKA_BOOTSTRAP": "localhost:1", "DATABASE_URL": "host=localhost port=1",
                                          "AI_MODE": "fake"})

    with TestClient(create_app(settings)) as client:
        response = client.get("/health")

    assert (response.status_code, response.json()) == (503, {"mode": "fake", "connected": False})


def test_health_is_ok_once_connected(kafka, database):
    settings = Settings.from_environment({"KAFKA_BOOTSTRAP": kafka, "DATABASE_URL": database, "AI_MODE": "off"})

    with TestClient(create_app(settings)) as client:
        for _ in range(100):
            response = client.get("/health")
            if response.status_code == 200:
                break
            time.sleep(0.2)

    assert (response.status_code, response.json()) == (200, {"mode": "off", "connected": True})


@pytest.mark.parametrize("listening", [True, False])
def test_health_notices_that_kafka_has_gone(listening):
    with socket.socket() as server:
        server.bind(("127.0.0.1", 0))
        if listening:
            server.listen()
        consumer = ReadingConsumer(f"127.0.0.1:{server.getsockname()[1]}", pipeline=None)
        consumer.connected = True  # as it stays while the library quietly tries to get the broker back

        assert asyncio.run(consumer.healthy()) == listening


def test_the_mode_decides_who_reads():
    def reader(mode):
        return reader_for(Settings.from_environment({"AI_MODE": mode, "AI_MODEL": "claude-sonnet-5-6"}))

    assert reader("off") is None
    assert reader("fake").model == "fake"
    assert reader("claude").model == "claude-sonnet-5-6"
    assert reader("claude").client.timeout == 120


def test_gemini_reads_when_it_is_the_key_given():
    reader = reader_for(Settings.from_environment({"GEMINI_API_KEY": "key"}))

    assert reader.model == "gemini-3.5-flash-lite"
    assert reader.name.startswith("gemini-3.5-flash-lite/")
