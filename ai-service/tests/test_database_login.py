"""The script Docker Compose runs to make the AI service's database login, against a real PostgreSQL."""

import asyncio
import time
from pathlib import Path

import psycopg
import pytest
from testcontainers.core.container import DockerContainer

from claimsai.store import Store
from conftest import free_port

SCRIPT = Path(__file__).parent.parent / "db-init.sql"


@pytest.fixture(scope="module")
def server():
    """A database set up like Compose's: the claims service owns its schema, then the script runs twice."""
    port = free_port()
    container = (DockerContainer("postgres:17-alpine").with_bind_ports(5432, port)
                 .with_env("POSTGRES_USER", "claims").with_env("POSTGRES_PASSWORD", "test")
                 .with_env("POSTGRES_DB", "claimsdesk")
                 .with_volume_mapping(str(SCRIPT), "/db-init.sql", "ro"))
    with container:
        owner = f"host=localhost port={port} user=claims password=test dbname=claimsdesk"
        for _ in range(120):
            try:
                psycopg.connect(owner, connect_timeout=2).close()
                break
            except psycopg.OperationalError:
                time.sleep(0.5)
        with psycopg.connect(owner, autocommit=True) as connection:
            connection.execute("create schema claims")
            connection.execute("create table claims.claim (id bigint)")
        for _ in range(2):
            code, output = container.get_wrapped_container().exec_run(
                ["psql", "-U", "claims", "-d", "claimsdesk", "-v", "ON_ERROR_STOP=1",
                 "-v", "password=ai-secret", "-f", "/db-init.sql"])
            assert code == 0, output.decode()
        yield f"host=localhost port={port} user=ai password=ai-secret dbname=claimsdesk"


def test_the_ai_login_cannot_read_claims(server):
    with psycopg.connect(server) as connection, pytest.raises(psycopg.errors.InsufficientPrivilege):
        connection.execute("select * from claims.claim")


def test_the_ai_login_can_keep_its_own_tables(server):
    async def scenario():
        store = Store(server)
        await store.prepare()
        await store.save_result("request-1", "payload")
        return await store.result("request-1")

    assert asyncio.run(scenario()) == "payload"
