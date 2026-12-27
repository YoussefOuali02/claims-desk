"""Real Kafka and PostgreSQL in containers, started once for the test run."""

import socket
import time

import psycopg
import pytest
from kafka_ready import wait_for_kafka
from testcontainers.core.container import DockerContainer


def free_port() -> int:
    with socket.socket() as server:
        server.bind(("127.0.0.1", 0))
        return server.getsockname()[1]


@pytest.fixture(scope="session")
def kafka():
    """The bootstrap address of a single Kafka node."""
    port = free_port()
    container = DockerContainer("apache/kafka:4.3.2").with_bind_ports(9092, port)
    for name, value in {
        "KAFKA_NODE_ID": "1",
        "KAFKA_PROCESS_ROLES": "broker,controller",
        "KAFKA_LISTENERS": "PLAINTEXT://:9092,CONTROLLER://:9093",
        "KAFKA_ADVERTISED_LISTENERS": f"PLAINTEXT://localhost:{port}",
        "KAFKA_CONTROLLER_LISTENER_NAMES": "CONTROLLER",
        "KAFKA_LISTENER_SECURITY_PROTOCOL_MAP": "CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT",
        "KAFKA_CONTROLLER_QUORUM_VOTERS": "1@localhost:9093",
        "KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR": "1",
        "KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS": "0",
    }.items():
        container.with_env(name, value)
    with container:
        address = f"localhost:{port}"
        wait_for_kafka(address)
        yield address


@pytest.fixture(scope="session")
def database():
    """The connection string of an empty PostgreSQL database."""
    port = free_port()
    container = (DockerContainer("postgres:17-alpine").with_bind_ports(5432, port)
                 .with_env("POSTGRES_PASSWORD", "test"))
    with container:
        conninfo = f"host=localhost port={port} user=postgres password=test dbname=postgres"
        for _ in range(120):
            try:
                psycopg.connect(conninfo, connect_timeout=2).close()
                break
            except psycopg.OperationalError:
                time.sleep(0.5)
        yield conninfo
