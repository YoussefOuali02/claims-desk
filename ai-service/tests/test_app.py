from fastapi.testclient import TestClient

from claimsai.app import create_app, reader_for
from claimsai.config import Settings


def test_health_answers_even_before_kafka_and_the_database_are_up():
    settings = Settings.from_environment({"KAFKA_BOOTSTRAP": "localhost:1", "DATABASE_URL": "host=localhost port=1",
                                          "AI_MODE": "fake"})

    with TestClient(create_app(settings)) as client:
        assert client.get("/health").json() == {"mode": "fake", "connected": False}


def test_the_mode_decides_who_reads():
    def reader(mode):
        return reader_for(Settings.from_environment({"AI_MODE": mode, "AI_MODEL": "claude-sonnet-5-6"}))

    assert reader("off") is None
    assert reader("fake").model == "fake"
    assert reader("claude").model == "claude-sonnet-5-6"


def test_gemini_reads_when_it_is_the_key_given():
    reader = reader_for(Settings.from_environment({"GEMINI_API_KEY": "key"}))

    assert reader.model == "gemini-3.5-flash-lite"
    assert reader.name.startswith("gemini-3.5-flash-lite/")
