import asyncio

from aiokafka.admin import AIOKafkaAdminClient


def wait_for_kafka(address: str) -> None:
    async def attempt() -> None:
        for _ in range(120):
            admin = AIOKafkaAdminClient(bootstrap_servers=address)
            try:
                await admin.start()
                await admin.list_topics()
                return
            except Exception:
                await asyncio.sleep(0.5)
            finally:
                await admin.close()
        raise RuntimeError("Kafka did not start")

    asyncio.run(attempt())
