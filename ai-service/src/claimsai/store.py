"""The AI service's own tables. Its database login can reach nothing else."""

import psycopg

from claimsai.contract import FileFacts


class Store:
    def __init__(self, conninfo: str):
        self.conninfo = conninfo

    async def prepare(self) -> None:
        async with await self._connect() as connection:
            # Only create the schema if it is missing: asking to create it needs a right the service may lack.
            found = await (await connection.execute("select to_regnamespace('ai')")).fetchone()
            if found[0] is None:
                await connection.execute("create schema ai")
            await connection.execute("""
                create table if not exists ai.reading_result (
                    request_id text primary key,
                    payload    text not null,
                    created_at timestamptz not null default now())""")
            await connection.execute("""
                create table if not exists ai.file_reading (
                    file_id bigint not null,
                    reader  text not null,
                    facts   text not null,
                    primary key (file_id, reader))""")
            await connection.execute("""
                create table if not exists ai.attempt (
                    request_id text primary key,
                    starts     int not null)""")

    async def start(self, request_id: str) -> int:
        """Notes that work on this request is starting, and says for which time."""
        return await self._value("insert into ai.attempt (request_id, starts) values (%s, 1) "
                                 "on conflict (request_id) do update set starts = ai.attempt.starts + 1 "
                                 "returning starts", (request_id,))

    async def result(self, request_id: str) -> str | None:
        """The answer already given to this request, if there is one."""
        return await self._value("select payload from ai.reading_result where request_id = %s", (request_id,))

    async def save_result(self, request_id: str, payload: str) -> None:
        await self._run("insert into ai.reading_result (request_id, payload) values (%s, %s) "
                        "on conflict do nothing", (request_id, payload))

    async def file_facts(self, file_id: int, reader: str) -> FileFacts | None:
        facts = await self._value("select facts from ai.file_reading where file_id = %s and reader = %s",
                                  (file_id, reader))
        return None if facts is None else FileFacts.model_validate_json(facts)

    async def save_file_facts(self, file_id: int, reader: str, facts: FileFacts) -> None:
        await self._run("insert into ai.file_reading (file_id, reader, facts) values (%s, %s, %s) "
                        "on conflict do nothing", (file_id, reader, facts.model_dump_json(by_alias=True)))

    async def _connect(self) -> psycopg.AsyncConnection:
        return await psycopg.AsyncConnection.connect(self.conninfo, autocommit=True, connect_timeout=5)

    async def _run(self, sql: str, values: tuple) -> None:
        async with await self._connect() as connection:
            await connection.execute(sql, values)

    async def _value(self, sql: str, values: tuple):
        async with await self._connect() as connection:
            row = await (await connection.execute(sql, values)).fetchone()
            return None if row is None else row[0]
