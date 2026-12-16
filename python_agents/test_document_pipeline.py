import json
import sys
import tempfile
import types
import unittest
from pathlib import Path
from unittest.mock import AsyncMock, Mock

from documents.chunker import TextChunker
from documents.embeddings import SentenceTransformerProvider
from documents.ingestion import DocumentIngestionService
from documents.local_source import LocalPDFSource
from documents.models import DocumentMetadata, ExtractedPage
from documents.pdf_extractor import CorruptPDFError, OCRRequiredError, PDFProcessingError, PDFTextExtractor
from documents.retrieval import DocumentRetrievalService
from documents.vector_store import ZillizVectorStore, chunk_rows
from document_consumer import RabbitSettings, handle_document_message, validate_document_event


def metadata(document_id="doc-1", organization_id=10, machine_id=7):
    return DocumentMetadata(document_id, organization_id, machine_id, "MANUAL", "Pump manual", "pump.pdf")


class PDFExtractionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        try:
            import pymupdf
        except ModuleNotFoundError as exc:
            raise unittest.SkipTest("PyMuPDF is installed from python_agents/requirements.txt") from exc
        cls.pymupdf = pymupdf

    def make_pdf(self, path: Path, pages: list[str]):
        document = self.pymupdf.open()
        for text in pages:
            page = document.new_page()
            if text:
                page.insert_text((72, 72), text)
        document.save(path)
        document.close()

    def test_extracts_clean_text_and_preserves_page_numbers(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "manual.pdf"
            fixture = Path(__file__).parent / "tests" / "fixtures" / "pump_manual.txt"
            text = fixture.read_text(encoding="utf-8")
            self.make_pdf(path, ["Pump\u00a0  model X\n\n\nCheck valve E-104 before operation.", text])
            pages = list(PDFTextExtractor().iter_pages(path))
        self.assertEqual([page.page_number for page in pages], [1, 2])
        self.assertIn("Pump model X", pages[0].text)
        self.assertIn("E-104", pages[0].text)
        self.assertNotIn("\n\n\n", pages[0].text)

    def test_scanned_or_empty_pdf_is_marked_for_ocr(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "scan.pdf"
            self.make_pdf(path, [""])
            with self.assertRaises(OCRRequiredError) as raised:
                list(PDFTextExtractor().iter_pages(path))
        self.assertEqual(raised.exception.pages, [1])

    def test_compressor_manual_fixture_keeps_alarm_codes_and_limits(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "compressor.pdf"
            fixture = Path(__file__).parent / "tests" / "fixtures" / "compressor_manual.txt"
            self.make_pdf(path, [fixture.read_text(encoding="utf-8")])
            extracted = "\n".join(page.text for page in PDFTextExtractor().iter_pages(path))
        self.assertIn("C-217", extracted)
        self.assertIn("110 degrees Celsius", extracted)

    def test_corrupt_pdf_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "broken.pdf"
            path.write_bytes(b"not a pdf")
            with self.assertRaises(CorruptPDFError):
                list(PDFTextExtractor().iter_pages(path))

    def test_unsupported_and_missing_sources_are_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "manual.txt"
            path.write_text("not a PDF")
            with self.assertRaises(PDFProcessingError):
                list(PDFTextExtractor().iter_pages(path))
            with self.assertRaises(PDFProcessingError):
                list(PDFTextExtractor().iter_pages(Path(directory) / "missing.pdf"))

    def test_file_size_limit_is_enforced(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "large.pdf"
            path.write_bytes(b"%PDF-file")
            with self.assertRaises(PDFProcessingError):
                list(PDFTextExtractor(max_file_bytes=1).iter_pages(path))


class ChunkingTests(unittest.TestCase):
    def test_chunks_overlap_and_keep_page_ranges(self):
        chunker = TextChunker(chunk_size=100, overlap=20, minimum_chunk_size=10)
        pages = [ExtractedPage(1, ("Bearing E-104: inspect the seal and lubrication system. " * 3)),
                 ExtractedPage(2, ("Warning: isolate electrical supply before service. " * 3))]
        chunks = list(chunker.chunk_pages(pages, metadata()))
        self.assertGreater(len(chunks), 2)
        self.assertEqual([chunk.chunk_index for chunk in chunks], list(range(len(chunks))))
        self.assertTrue(any(chunk.page_start == 1 and chunk.page_end == 2 for chunk in chunks))
        self.assertTrue(any(chunks[index].text[-12:].strip() in chunks[index + 1].text
                            for index in range(len(chunks) - 1)))
        self.assertTrue(all(chunk.document_id == "doc-1" and chunk.organization_id == 10 for chunk in chunks))

    def test_chunker_rejects_invalid_overlap(self):
        with self.assertRaises(ValueError):
            TextChunker(chunk_size=10, overlap=10)


class EmbeddingAndIngestionTests(unittest.TestCase):
    def test_embedding_model_is_configurable_and_dimension_checked(self):
        class Model:
            def __init__(self, name):
                self.name = name
            def get_sentence_embedding_dimension(self):
                return 3
            def encode(self, texts, **kwargs):
                return [[1.0, 0.0, 0.0] for _ in texts]

        module = types.ModuleType("sentence_transformers")
        module.SentenceTransformer = Model
        with unittest.mock.patch.dict(sys.modules, {"sentence_transformers": module}):
            encoder = SentenceTransformerProvider("local/test-model", 3)
            self.assertEqual(encoder.embed(["pump"]), [[1.0, 0.0, 0.0]])
            with self.assertRaises(ValueError):
                SentenceTransformerProvider("local/test-model", 384)

    def test_chunk_rows_preserve_metadata_and_deterministic_identity(self):
        chunk = next(TextChunker(chunk_size=500, overlap=0, minimum_chunk_size=5).chunk_pages(
            [ExtractedPage(4, "A technician should inspect the drive belt for wear.")], metadata()))
        row_a = chunk_rows([chunk], [[0.1, 0.2]])[0]
        row_b = chunk_rows([chunk], [[0.1, 0.2]])[0]
        self.assertEqual(row_a["chunk_id"], row_b["chunk_id"])
        self.assertEqual(row_a["page_start"], 4)
        self.assertEqual(row_a["machine_id"], 7)
        self.assertEqual(row_a["metadata"], {})

    def test_ingestion_replaces_document_and_batches_embeddings(self):
        class Extractor:
            def iter_pages(self, source):
                yield ExtractedPage(1, "Inspect pump bearings, seals, lubrication, and warning code E-104. " * 4)
                yield ExtractedPage(2, "Disconnect the power supply before any maintenance work. " * 4)

        class Encoder:
            dimensions = 3
            def __init__(self):
                self.calls = []
            def embed(self, texts):
                self.calls.append(list(texts))
                return [[0.1, 0.2, 0.3] for _ in texts]

        class Store:
            dimensions = 3
            def __init__(self):
                self.documents = {}
            def replace_document(self, document_id, organization_id, rows):
                self.documents[(organization_id, document_id)] = list(rows)

        encoder, store = Encoder(), Store()
        service = DocumentIngestionService(Extractor(), TextChunker(120, 20, 10), encoder, store, 2)
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "manual.pdf"
            source.touch()
            first = service.ingest_pdf(source, metadata())
            second = service.ingest_pdf(source, metadata())
        self.assertGreater(first, 1)
        self.assertEqual(first, second)
        self.assertEqual(len(store.documents[(10, "doc-1")]), second)
        self.assertTrue(encoder.calls)

    def test_embedding_failure_keeps_existing_vector_version(self):
        class Extractor:
            def iter_pages(self, source):
                yield ExtractedPage(1, "Pump maintenance procedure includes bearing and seal checks.")
        class Encoder:
            dimensions = 3
            def embed(self, texts):
                raise RuntimeError("local model unavailable")
        store = Mock()
        store.dimensions = 3
        service = DocumentIngestionService(Extractor(), TextChunker(500, 0, 5), Encoder(), store)
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "manual.pdf"
            source.touch()
            with self.assertRaisesRegex(RuntimeError, "local model unavailable"):
                service.ingest_pdf(source, metadata())
        store.replace_document.assert_not_called()


class RetrievalTests(unittest.TestCase):
    def test_retrieval_passes_tenant_and_machine_scope(self):
        class Encoder:
            dimensions = 2
            def embed(self, texts):
                return [[1.0, 0.0]]
        class Store:
            dimensions = 2
            def __init__(self):
                self.args = None
            def search(self, *args):
                self.args = args
                return []
        store = Store()
        service = DocumentRetrievalService(Encoder(), store)
        self.assertEqual(service.retrieve(10, 7, "bearing failure", limit=4, document_types=["MANUAL"]), [])
        self.assertEqual(store.args, ([1.0, 0.0], 10, 7, 4, ["MANUAL"]))

    def test_retrieval_rejects_invalid_identifiers_and_blank_queries(self):
        class Encoder:
            dimensions = 2
            def embed(self, texts):
                return [[1.0, 0.0]]
        class Store:
            dimensions = 2
        service = DocumentRetrievalService(Encoder(), Store())
        with self.assertRaises(ValueError):
            service.retrieve(0, 7, "query")
        with self.assertRaises(ValueError):
            service.retrieve(10, 7, "  ")

    def test_zilliz_filter_enforces_organization_and_machine_scope(self):
        class Client:
            def search(self, **kwargs):
                self.filter = kwargs["filter"]
                return [[]]
        store = object.__new__(ZillizVectorStore)
        store.client, store.collection, store.dimensions = Client(), "chunks", 2
        self.assertEqual(store.search([0.2, 0.3], 10, 7, 5), [])
        self.assertEqual(store.client.filter, "organization_id == 10 and (machine_id == 7 or machine_id == 0)")

    def test_no_retrieval_hits_returns_empty_list(self):
        class Client:
            def search(self, **kwargs):
                return [[]]
        store = object.__new__(ZillizVectorStore)
        store.client, store.collection, store.dimensions = Client(), "chunks", 2
        self.assertEqual(store.search([0.2, 0.3], 10, 7, 5), [])

    def test_vector_search_returns_real_source_metadata(self):
        class Client:
            def search(self, **kwargs):
                return [[{"distance": 0.91, "entity": {
                    "document_id": "manual-100", "document_name": "Pump manual",
                    "machine_id": 7, "page_start": 4, "page_end": 5,
                    "document_type": "MANUAL", "chunk_text": "Lubricate the bearings every 1000 hours.",
                    "metadata": {"section": "Maintenance"},
                }}]]
        store = object.__new__(ZillizVectorStore)
        store.client, store.collection, store.dimensions = Client(), "chunks", 2
        result = store.search([0.2, 0.3], 10, 7, 5)
        self.assertEqual(result[0].document_id, "manual-100")
        self.assertEqual(result[0].page_start, 4)
        self.assertAlmostEqual(result[0].similarity, 0.91)
        self.assertEqual(result[0].metadata["section"], "Maintenance")

    def test_vector_collection_schema_and_batched_document_replacement(self):
        class DataType:
            VARCHAR, INT64, JSON, FLOAT_VECTOR = "varchar", "int64", "json", "float_vector"
        class Schema:
            def __init__(self):
                self.fields = []
            def add_field(self, name, datatype, **kwargs):
                self.fields.append((name, datatype, kwargs))
        class IndexParams:
            def __init__(self):
                self.items = []
            def add_index(self, **kwargs):
                self.items.append(kwargs)
        class Client:
            def __init__(self):
                self.schema = Schema()
                self.indexes = IndexParams()
                self.deleted = []
                self.inserted = []
            def has_collection(self, name):
                return False
            def create_schema(self, **kwargs):
                return self.schema
            def prepare_index_params(self):
                return self.indexes
            def create_collection(self, **kwargs):
                self.created = kwargs
            def load_collection(self, **kwargs):
                self.loaded = kwargs
            def delete(self, **kwargs):
                self.deleted.append(kwargs)
            def insert(self, **kwargs):
                self.inserted.append(kwargs["data"])
        module = types.ModuleType("pymilvus")
        module.DataType = DataType
        module.MilvusClient = Mock()
        client = Client()
        with unittest.mock.patch.dict(sys.modules, {"pymilvus": module}):
            store = ZillizVectorStore("https://example.test", "user:pass", "chunks", 3, client=client)
        vector_field = next(field for field in client.schema.fields if field[0] == "embedding")
        self.assertEqual(vector_field[2]["dim"], 3)
        self.assertTrue(any(item["field_name"] == "organization_id" for item in client.indexes.items))
        rows = [{"chunk_id": str(index)} for index in range(130)]
        store.replace_document("doc-1", 10, rows)
        self.assertEqual([len(batch) for batch in client.inserted], [128, 2])
        self.assertIn('organization_id == 10', client.deleted[0]["filter"])


class LocalSourceAndDocumentEventTests(unittest.IsolatedAsyncioTestCase):
    def test_local_source_rejects_paths_outside_root(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "input"
            root.mkdir()
            outside = Path(directory) / "outside.pdf"
            outside.touch()
            with self.assertRaises(ValueError):
                LocalPDFSource(root).resolve(str(outside))

    def test_local_source_accepts_absolute_windows_path_inside_root(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "input"
            root.mkdir()
            source = root / "pump.pdf"
            source.touch()
            self.assertEqual(LocalPDFSource(root).resolve(str(source)), source.resolve())

    def test_document_event_validation(self):
        event = {"schemaVersion": 1, "documentId": "m-10", "organizationId": 10, "machineId": 7,
                 "documentType": "MANUAL", "documentName": "Pump manual", "filePath": "pump.pdf"}
        self.assertEqual(validate_document_event(json.dumps(event).encode())["documentId"], "m-10")
        with self.assertRaises(ValueError):
            validate_document_event(b'{"documentId":"m-10"}')

    async def test_document_message_acknowledges_only_after_ingestion(self):
        from incident_consumer import ProcessedEvents
        class FakeMessage:
            def __init__(self, body, **kwargs):
                self.body, self.kwargs = body, kwargs
        aio_module = types.ModuleType("aio_pika")
        aio_module.DeliveryMode = types.SimpleNamespace(PERSISTENT=2)
        aio_module.Message = FakeMessage
        body = json.dumps({"schemaVersion": 1, "documentId": "m-10", "organizationId": 10, "machineId": 7,
                           "documentType": "MANUAL", "documentName": "Pump manual",
                           "filePath": "pump.pdf"}).encode()
        message = types.SimpleNamespace(body=body, headers={}, message_id="event-1", ack=AsyncMock())
        processed = Mock(spec=ProcessedEvents)
        processed.contains.return_value = False
        ingestor = Mock()
        ingestor.ingest_pdf.return_value = 3
        source = Mock()
        source.resolve.return_value = Path("pump.pdf")
        with unittest.mock.patch.dict(sys.modules, {"aio_pika": aio_module}):
            await handle_document_message(message, AsyncMock(), AsyncMock(), processed,
                                          RabbitSettings(), Mock(), ingestor, source)
        ingestor.ingest_pdf.assert_called_once()
        processed.add.assert_called_once_with("event-1")
        message.ack.assert_awaited_once()

    async def test_document_failure_is_retried_without_ack_before_retry_publish(self):
        from incident_consumer import ProcessedEvents
        class FakeMessage:
            def __init__(self, body, **kwargs):
                self.body, self.kwargs = body, kwargs
        aio_module = types.ModuleType("aio_pika")
        aio_module.DeliveryMode = types.SimpleNamespace(PERSISTENT=2)
        aio_module.Message = FakeMessage
        body = json.dumps({"schemaVersion": 1, "documentId": "manual-100", "organizationId": 10,
                           "documentType": "MANUAL", "documentName": "Manual",
                           "filePath": "pump.pdf"}).encode()
        message = types.SimpleNamespace(body=body, headers={}, message_id="event-retry", ack=AsyncMock())
        processed = Mock(spec=ProcessedEvents)
        processed.contains.return_value = False
        ingestor = Mock()
        ingestor.ingest_pdf.side_effect = RuntimeError("temporary vector store failure")
        source = Mock()
        source.resolve.return_value = Path("pump.pdf")
        retry_exchange = types.SimpleNamespace(publish=AsyncMock())
        with unittest.mock.patch.dict(sys.modules, {"aio_pika": aio_module}):
            await handle_document_message(message, retry_exchange, AsyncMock(), processed,
                                          RabbitSettings(), Mock(), ingestor, source)
        retry_exchange.publish.assert_awaited_once()
        self.assertEqual(retry_exchange.publish.await_args.args[0].kwargs["headers"]["x-retry-count"], 1)
        message.ack.assert_awaited_once()

    async def test_exhausted_document_event_is_sent_to_document_dlq(self):
        from incident_consumer import ProcessedEvents
        class FakeMessage:
            def __init__(self, body, **kwargs):
                self.body, self.kwargs = body, kwargs
        aio_module = types.ModuleType("aio_pika")
        aio_module.DeliveryMode = types.SimpleNamespace(PERSISTENT=2)
        aio_module.Message = FakeMessage
        body = json.dumps({"schemaVersion": 1, "documentId": "manual-100", "organizationId": 10,
                           "documentType": "MANUAL", "documentName": "Manual",
                           "filePath": "pump.pdf"}).encode()
        message = types.SimpleNamespace(body=body, headers={"x-retry-count": 3},
                                        message_id="event-dead", ack=AsyncMock())
        processed = Mock(spec=ProcessedEvents)
        processed.contains.return_value = False
        ingestor = Mock()
        ingestor.ingest_pdf.side_effect = RuntimeError("persistent vector failure")
        source = Mock()
        source.resolve.return_value = Path("pump.pdf")
        retry_exchange, dead_exchange = AsyncMock(), AsyncMock()
        with unittest.mock.patch.dict(sys.modules, {"aio_pika": aio_module}):
            await handle_document_message(message, retry_exchange, dead_exchange, processed,
                                          RabbitSettings(), Mock(), ingestor, source)
        dead_exchange.publish.assert_awaited_once()
        retry_exchange.publish.assert_not_awaited()
        message.ack.assert_awaited_once()


if __name__ == "__main__":
    unittest.main()
