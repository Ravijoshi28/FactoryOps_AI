"""RabbitMQ consumer for versioned FactoryOps incident-created events."""
from __future__ import annotations

import json
import logging
import os
import re
import sqlite3
import asyncio
from dataclasses import dataclass
from datetime import datetime
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Any
from urllib.parse import quote

from typing import TYPE_CHECKING

if TYPE_CHECKING:
    import aio_pika

try:
    from dotenv import load_dotenv
except ModuleNotFoundError:
    pass
else:
    load_dotenv(Path(__file__).with_name(".env"))

logger = logging.getLogger("factoryops.incident_consumer")
_CORRELATION_ID = re.compile(r"^[A-Za-z0-9._:-]{1,128}$")


def _correlation_id(message, fallback: int | str = "unknown") -> str:
    value = str(getattr(message, "correlation_id", None) or fallback)
    if _CORRELATION_ID.fullmatch(value):
        return value
    fallback_value = str(fallback)
    return fallback_value if _CORRELATION_ID.fullmatch(fallback_value) else "unknown"


@dataclass(frozen=True)
class Settings:
    host: str = os.getenv("RABBITMQ_HOST", "localhost")
    port: int = int(os.getenv("RABBITMQ_PORT", "5672"))
    username: str = os.getenv("RABBITMQ_USERNAME", "factoryops")
    password: str = os.getenv("RABBITMQ_PASSWORD", "")
    exchange: str = os.getenv("RABBITMQ_EXCHANGE", "factoryops.events")
    queue: str = os.getenv("RABBITMQ_QUEUE", "factoryops.incidents")
    routing_key: str = os.getenv("RABBITMQ_ROUTING_KEY", "incident.created")
    retry_exchange: str = os.getenv("RABBITMQ_RETRY_EXCHANGE", "factoryops.retry")
    retry_queue: str = os.getenv("RABBITMQ_RETRY_QUEUE", "factoryops.incidents.retry")
    dead_letter_queue: str = os.getenv("RABBITMQ_DEAD_LETTER_QUEUE", "factoryops.incidents.dlq")
    retry_delay_ms: int = int(os.getenv("RABBITMQ_RETRY_DELAY_MS", "5000"))
    max_retries: int = int(os.getenv("RABBITMQ_MAX_RETRIES", "3"))
    idempotency_db: str = os.getenv("IDEMPOTENCY_DB", "processed_events.sqlite3")
    backend_url: str = os.getenv("DIAGNOSIS_BACKEND_URL", "http://localhost:8080")
    backend_timeout_seconds: float = float(os.getenv("DIAGNOSIS_BACKEND_TIMEOUT_SECONDS", "10"))

    @property
    def amqp_url(self) -> str:
        return f"amqp://{quote(self.username, safe='')}:{quote(self.password, safe='')}@{self.host}:{self.port}/"


def validate_event(payload: bytes) -> dict[str, Any]:
    try:
        event = json.loads(payload)
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise ValueError("message is not valid UTF-8 JSON") from exc
    if not isinstance(event, dict):
        raise ValueError("event must be a JSON object")
    required = ("schemaVersion", "incidentId", "organizationId", "machineId", "severity", "detectedAt")
    if any(key not in event for key in required):
        raise ValueError("event is missing required fields")
    for key in ("schemaVersion", "incidentId", "organizationId", "machineId"):
        if type(event[key]) is not int or event[key] <= 0:
            raise ValueError(f"{key} must be a positive integer")
    if event["schemaVersion"] != 1:
        raise ValueError("unsupported schemaVersion")
    if event["severity"] not in {"LOW", "MEDIUM", "HIGH", "CRITICAL"}:
        raise ValueError("severity is invalid")
    try:
        datetime.fromisoformat(event["detectedAt"].replace("Z", "+00:00"))
    except (AttributeError, ValueError) as exc:
        raise ValueError("detectedAt must be an ISO-8601 timestamp") from exc
    for key in ("temperature", "vibration", "operatingHours", "noiseLevel"):
        value = event.get(key)
        if value is not None:
            try:
                if not Decimal(str(value)).is_finite():
                    raise InvalidOperation
            except (InvalidOperation, ValueError) as exc:
                raise ValueError(f"{key} must be a finite number or null") from exc
    return event


class ProcessedEvents:
    """SQLite-backed inbox so redelivery after restart remains idempotent."""
    def __init__(self, filename: str):
        path = Path(filename)
        if str(path.parent) not in ("", "."):
            path.parent.mkdir(parents=True, exist_ok=True)
        self.connection = sqlite3.connect(path)
        self.connection.execute("CREATE TABLE IF NOT EXISTS processed (event_id TEXT PRIMARY KEY, processed_at TEXT NOT NULL)")
        self.connection.commit()

    def contains(self, event_id: str) -> bool:
        return self.connection.execute("SELECT 1 FROM processed WHERE event_id = ?", (event_id,)).fetchone() is not None

    def add(self, event_id: str) -> None:
        with self.connection:
            self.connection.execute("INSERT OR IGNORE INTO processed VALUES (?, ?)",
                                    (event_id, datetime.now().astimezone().isoformat()))

    def close(self) -> None:
        self.connection.close()


async def declare_topology(channel: aio_pika.abc.AbstractChannel, settings: Settings):
    from aio_pika import ExchangeType
    events = await channel.declare_exchange(settings.exchange, ExchangeType.DIRECT, durable=True)
    retries = await channel.declare_exchange(settings.retry_exchange, ExchangeType.DIRECT, durable=True)
    queue = await channel.declare_queue(settings.queue, durable=True)
    await queue.bind(events, routing_key=settings.routing_key)
    retry = await channel.declare_queue(settings.retry_queue, durable=True, arguments={
        "x-message-ttl": settings.retry_delay_ms,
        "x-dead-letter-exchange": settings.exchange,
        "x-dead-letter-routing-key": settings.routing_key,
    })
    await retry.bind(retries, routing_key=settings.routing_key)
    dead = await channel.declare_queue(settings.dead_letter_queue, durable=True)
    return queue, retries, channel.default_exchange


async def handle_message(message: aio_pika.IncomingMessage, retries, dead_letter_exchange,
                         processed: ProcessedEvents, settings: Settings, processor=None) -> None:
    from aio_pika import DeliveryMode, Message
    from diagnosis.backend import IncidentContextMismatchError, PermanentBackendError
    retry_count = int((message.headers or {}).get("x-retry-count", 0))
    event = None
    correlation_id = _correlation_id(message, getattr(message, "message_id", None) or "unknown")
    try:
        event = validate_event(message.body)
        correlation_id = _correlation_id(message, event["incidentId"])
        event_id = str(message.message_id or event["incidentId"])
        if processed.contains(event_id):
            logger.info("Duplicate incident event acknowledged incidentId=%s", event["incidentId"])
            await message.ack()
            return
        logger.info("Processing incident event incidentId=%s machineId=%s correlationId=%s",
                    event["incidentId"], event["machineId"], correlation_id)
        if processor is not None:
            await asyncio.to_thread(processor.process, event, correlation_id)
        processed.add(event_id)
        await message.ack()
    except PermanentBackendError as exc:
        logger.error("Permanent diagnosis backend rejection incidentId=%s: %s",
                     event.get("incidentId") if event else "unknown", exc)
        if processor is not None and event is not None:
            failure_code = ("INVALID_OR_MISMATCHED_CONTEXT"
                            if isinstance(exc, IncidentContextMismatchError)
                            else "PERMANENT_BACKEND_ERROR")
            try:
                await asyncio.to_thread(processor.mark_failed, event["incidentId"],
                                        failure_code, correlation_id)
            except Exception:
                logger.exception("Could not persist permanent diagnosis failure incidentId=%s",
                                 event["incidentId"])
        await dead_letter_exchange.publish(Message(message.body, delivery_mode=DeliveryMode.PERSISTENT,
                                                   message_id=message.message_id, correlation_id=correlation_id,
                                                   headers=message.headers),
                                           routing_key=settings.dead_letter_queue)
        await message.ack()
    except ValueError as exc:
        logger.error("Rejecting invalid incident event: %s", exc)
        if processor is not None and event is not None:
            try:
                await asyncio.to_thread(processor.mark_failed, event["incidentId"],
                                        "INVALID_OR_MISMATCHED_CONTEXT", correlation_id)
            except Exception:
                logger.exception("Could not persist terminal diagnosis failure incidentId=%s", event["incidentId"])
        await dead_letter_exchange.publish(Message(message.body, delivery_mode=DeliveryMode.PERSISTENT,
                                                   message_id=message.message_id, correlation_id=correlation_id,
                                                   headers=message.headers),
                                           routing_key=settings.dead_letter_queue)
        await message.ack()
    except Exception:
        logger.exception("Incident event processing failed")
        if retry_count < settings.max_retries:
            headers = dict(message.headers or {})
            headers["x-retry-count"] = retry_count + 1
            await retries.publish(Message(message.body, delivery_mode=DeliveryMode.PERSISTENT,
                                          message_id=message.message_id, correlation_id=correlation_id,
                                          headers=headers),
                                  routing_key=settings.routing_key)
            await message.ack()
        else:
            if processor is not None and event is not None:
                try:
                    await asyncio.to_thread(processor.mark_failed, event["incidentId"],
                                            "RETRIES_EXHAUSTED", correlation_id)
                except Exception:
                    logger.exception("Could not persist exhausted diagnosis failure incidentId=%s", event["incidentId"])
            await dead_letter_exchange.publish(Message(message.body, delivery_mode=DeliveryMode.PERSISTENT,
                                                       message_id=message.message_id, correlation_id=correlation_id,
                                                       headers=message.headers),
                                               routing_key=settings.dead_letter_queue)
            await message.ack()


async def consume(settings: Settings | None = None) -> None:
    import aio_pika
    from diagnosis.backend import create_live_processor
    settings = settings or Settings()
    processed = ProcessedEvents(settings.idempotency_db)
    processor = None
    try:
        processor = create_live_processor(settings)
        connection = await aio_pika.connect_robust(settings.amqp_url)
        async with connection:
            channel = await connection.channel()
            await channel.set_qos(prefetch_count=1)
            queue, retries, dead_letter_exchange = await declare_topology(channel, settings)
            logger.info("Waiting for incident events queue=%s", settings.queue)
            async with queue.iterator() as iterator:
                async for message in iterator:
                    await handle_message(message, retries, dead_letter_exchange, processed, settings, processor)
    finally:
        processed.close()
        if processor is not None:
            processor.backend.close()


if __name__ == "__main__":
    logging.basicConfig(level=os.getenv("LOG_LEVEL", "INFO"),
                        format="%(asctime)s %(levelname)s %(name)s %(message)s")
    import asyncio
    asyncio.run(consume())
