"""Consumes document-uploaded metadata events; PDF bytes never travel over RabbitMQ. ingestion pipeline"""
from __future__ import annotations

import asyncio
import json
import logging
import os
from dataclasses import dataclass
from pathlib import Path
from typing import TYPE_CHECKING, Any

if TYPE_CHECKING:
    import aio_pika

from incident_consumer import ProcessedEvents
from documents.config import DocumentSettings
from documents.ingestion import make_ingestion_service
from documents.local_source import LocalPDFSource
from documents.models import DocumentMetadata
from documents.pdf_extractor import PDFProcessingError

logger = logging.getLogger("factoryops.documents.consumer")


@dataclass(frozen=True)
class RabbitSettings:
    host: str = os.getenv("RABBITMQ_HOST", "localhost")
    port: int = int(os.getenv("RABBITMQ_PORT", "5672"))
    username: str = os.getenv("RABBITMQ_USERNAME", "factoryops")
    password: str = os.getenv("RABBITMQ_PASSWORD", "")
    exchange: str = os.getenv("RABBITMQ_EXCHANGE", "factoryops.events")
    routing_key: str = os.getenv("DOCUMENT_ROUTING_KEY", "document.uploaded")
    queue: str = os.getenv("DOCUMENT_QUEUE", "factoryops.documents")
    retry_exchange: str = os.getenv("RABBITMQ_RETRY_EXCHANGE", "factoryops.retry")
    retry_queue: str = os.getenv("DOCUMENT_RETRY_QUEUE", "factoryops.documents.retry")
    dead_letter_queue: str = os.getenv("DOCUMENT_DEAD_LETTER_QUEUE", "factoryops.documents.dlq")
    retry_delay_ms: int = int(os.getenv("RABBITMQ_RETRY_DELAY_MS", "5000"))
    max_retries: int = int(os.getenv("RABBITMQ_MAX_RETRIES", "3"))
    idempotency_db: str = str(DocumentSettings().idempotency_db)

    @property
    def url(self) -> str:
        from urllib.parse import quote
        return f"amqp://{quote(self.username, safe='')}:{quote(self.password, safe='')}@{self.host}:{self.port}/"


def validate_document_event(payload: bytes) -> dict[str, Any]:
    try:
        event = json.loads(payload)
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise ValueError("document event must be valid UTF-8 JSON") from exc
    if not isinstance(event, dict):
        raise ValueError("document event must be a JSON object")
    if type(event.get("schemaVersion")) is not int or event["schemaVersion"] != 1:
        raise ValueError("unsupported document event schemaVersion")
    for key in ("documentId", "documentType", "documentName", "filePath"):
        if not isinstance(event.get(key), (str, int)) or not str(event[key]).strip():
            raise ValueError(f"{key} is required")
    if isinstance(event["documentId"], bool):
        raise ValueError("documentId is invalid")
    if type(event.get("organizationId")) is not int or event["organizationId"] <= 0:
        raise ValueError("organizationId must be a positive integer")
    machine_id = event.get("machineId")
    if machine_id is not None and (type(machine_id) is not int or machine_id <= 0):
        raise ValueError("machineId must be a positive integer or null")
    return event


async def declare_document_topology(channel, settings: RabbitSettings):
    from aio_pika import ExchangeType
    exchange = await channel.declare_exchange(settings.exchange, ExchangeType.DIRECT, durable=True)
    retry_exchange = await channel.declare_exchange(settings.retry_exchange, ExchangeType.DIRECT, durable=True)
    queue = await channel.declare_queue(settings.queue, durable=True)
    await queue.bind(exchange, routing_key=settings.routing_key)
    retry = await channel.declare_queue(settings.retry_queue, durable=True, arguments={
        "x-message-ttl": settings.retry_delay_ms,
        "x-dead-letter-exchange": settings.exchange,
        "x-dead-letter-routing-key": settings.routing_key,
    })
    await retry.bind(retry_exchange, routing_key=settings.routing_key)
    await channel.declare_queue(settings.dead_letter_queue, durable=True)
    return queue, retry_exchange, channel.default_exchange


async def handle_document_message(message, retry_exchange, dead_exchange, processed: ProcessedEvents,
                                  rabbit: RabbitSettings, document: DocumentSettings,
                                  ingestor, source: LocalPDFSource) -> None:
    from aio_pika import DeliveryMode, Message
    retries = int((message.headers or {}).get("x-retry-count", 0))
    try:
        event = validate_document_event(message.body)
        event_id = str(message.message_id or f"{event['organizationId']}:{event['documentId']}")
        if processed.contains(event_id):
            logger.info("Duplicate document event acknowledged documentId=%s", event["documentId"])
            await message.ack()
            return
        pdf_path = source.resolve(str(event["filePath"]))
        metadata = DocumentMetadata(
            document_id=str(event["documentId"]), organization_id=event["organizationId"],
            machine_id=event.get("machineId"), document_type=str(event["documentType"]),
            document_name=str(event["documentName"]), source_uri=str(pdf_path),
            attributes=event.get("metadata", {}),
        )
        count = await asyncio.to_thread(ingestor.ingest_pdf, pdf_path, metadata)
        processed.add(event_id)
        logger.info("Processed document event documentId=%s organizationId=%s chunks=%s",
                    metadata.document_id, metadata.organization_id, count)
        await message.ack()
    except (ValueError, PDFProcessingError) as exc:
        logger.error("Document requires correction or OCR; sending to document DLQ: %s", exc)
        await dead_exchange.publish(Message(message.body, delivery_mode=DeliveryMode.PERSISTENT,
                                            message_id=message.message_id, headers=message.headers),
                                    routing_key=rabbit.dead_letter_queue)
        await message.ack()
    except Exception:
        logger.exception("Document ingestion failed")
        if retries < rabbit.max_retries:
            headers = dict(message.headers or {})
            headers["x-retry-count"] = retries + 1
            await retry_exchange.publish(Message(message.body, delivery_mode=DeliveryMode.PERSISTENT,
                                                message_id=message.message_id, headers=headers),
                                        routing_key=rabbit.routing_key)
        else:
            await dead_exchange.publish(Message(message.body, delivery_mode=DeliveryMode.PERSISTENT,
                                                message_id=message.message_id, headers=message.headers),
                                        routing_key=rabbit.dead_letter_queue)
        await message.ack()


async def consume() -> None:
    import aio_pika
    rabbit = RabbitSettings()
    document = DocumentSettings()
    source = LocalPDFSource(document.document_storage_root)
    ingestor = make_ingestion_service(document)
    processed = ProcessedEvents(rabbit.idempotency_db)
    try:
        connection = await aio_pika.connect_robust(rabbit.url)
        async with connection:
            channel = await connection.channel()
            await channel.set_qos(prefetch_count=1)
            queue, retry_exchange, dead_exchange = await declare_document_topology(channel, rabbit)
            logger.info("Waiting for document events queue=%s", rabbit.queue)
            async with queue.iterator() as iterator:
                async for message in iterator:
                    await handle_document_message(message, retry_exchange, dead_exchange,
                                                  processed, rabbit, document, ingestor, source)
    finally:
        processed.close()


if __name__ == "__main__":
    logging.basicConfig(level=os.getenv("LOG_LEVEL", "INFO"),
                        format="%(asctime)s %(levelname)s %(name)s %(message)s")
    asyncio.run(consume())
