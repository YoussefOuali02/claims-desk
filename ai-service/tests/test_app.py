from fastapi.testclient import TestClient

from claimsai.app import create_app
from claimsai.config import Settings


def test_health_answers_even_before_kafka_and_the_database_are_up():
    settings = Settings.from_environment({"KAFKA_BOOTSTRAP": "localhost:1", "DATABASE_URL": "host=localhost port=1",
                                          "AI_MODE": "fake"})

    with TestClient(create_app(settings)) as client:
        assert client.get("/health").json() == {"mode": "fake", "connected": False}
