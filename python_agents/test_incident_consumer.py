import tempfile
import sys
import types
import unittest
from pathlib import Path
from unittest.mock import AsyncMock, Mock

from incident_consumer import ProcessedEvents, Settings, handle_message, validate_event


VALID = b'{"schemaVersion":1,"incidentId":30,"organizationId":7,"machineId":20,"severity":"HIGH","detectedAt":"2026-12-11T10:00:00Z","temperature":125.5,"vibration":0.1,"operatingHours":45,"noiseLevel":null}'


class ValidateEventTests(unittest.TestCase):
    def test_valid_event_is_parsed(self):
        self.assertEqual(validate_event(VALID)["incidentId"], 30)

    def test_invalid_json_is_rejected(self):
        with self.assertRaises(ValueError):
            validate_event(b"not json")

    def test_missing_required_field_is_rejected(self):
        with self.assertRaises(ValueError):
            validate_event(b'{"schemaVersion":1}')

    def test_invalid_severity_is_rejected(self):
        with self.assertRaises(ValueError):
            validate_event(VALID.replace(b"HIGH", b"URGENT"))


class IdempotencyTests(unittest.TestCase):
    def test_processed_event_survives_store_reopen(self):
        with tempfile.TemporaryDirectory() as directory:
            path = str(Path(directory) / "events.sqlite3")
            store = ProcessedEvents(path)
            store.add("30")
            store.close()
            reopened = ProcessedEvents(path)
            try:
                self.assertTrue(reopened.contains("30"))
                self.assertFalse(reopened.contains("31"))
            finally:
                reopened.close()


class ConsumerDeliveryTests(unittest.IsolatedAsyncioTestCase):
    class FakeMessage:
        def __init__(self, body, **kwargs):
            self.body = body
            self.kwargs = kwargs

    def setUp(self):
        module = types.ModuleType("aio_pika")
        module.DeliveryMode = types.SimpleNamespace(PERSISTENT=2)
        module.Message = self.FakeMessage
        self.module_patch = unittest.mock.patch.dict(sys.modules, {"aio_pika": module})
        self.module_patch.start()
        self.addCleanup(self.module_patch.stop)
        self.message = types.SimpleNamespace(body=VALID, headers={}, message_id="30", ack=AsyncMock())
        self.retries = types.SimpleNamespace(publish=AsyncMock())
        self.dead = types.SimpleNamespace(publish=AsyncMock())
        self.settings = Settings(max_retries=2, idempotency_db=":memory:")

    async def test_success_is_recorded_then_acknowledged(self):
        store = Mock()
        store.contains.return_value = False
        await handle_message(self.message, self.retries, self.dead, store, self.settings)
        store.add.assert_called_once_with("30")
        self.message.ack.assert_awaited_once()
        self.retries.publish.assert_not_awaited()

    async def test_duplicate_is_acknowledged_without_processing(self):
        store = Mock()
        store.contains.return_value = True
        await handle_message(self.message, self.retries, self.dead, store, self.settings)
        store.add.assert_not_called()
        self.message.ack.assert_awaited_once()

    async def test_processing_failure_is_republished_to_retry_queue(self):
        store = Mock()
        store.contains.side_effect = RuntimeError("temporary store failure")
        await handle_message(self.message, self.retries, self.dead, store, self.settings)
        sent = self.retries.publish.await_args.args[0]
        self.assertEqual(sent.kwargs["headers"]["x-retry-count"], 1)
        self.message.ack.assert_awaited_once()
        self.dead.publish.assert_not_awaited()

    async def test_exhausted_retry_is_sent_to_dead_letter_queue(self):
        self.message.headers = {"x-retry-count": 2}
        store = Mock()
        store.contains.side_effect = RuntimeError("persistent store failure")
        await handle_message(self.message, self.retries, self.dead, store, self.settings)
        self.dead.publish.assert_awaited_once()
        self.message.ack.assert_awaited_once()
        self.retries.publish.assert_not_awaited()

    async def test_invalid_event_goes_directly_to_dead_letter_queue(self):
        self.message.body = b"invalid json"
        await handle_message(self.message, self.retries, self.dead, Mock(), self.settings)
        self.dead.publish.assert_awaited_once()
        self.message.ack.assert_awaited_once()


if __name__ == "__main__":
    unittest.main()
