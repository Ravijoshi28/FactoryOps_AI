from __future__ import annotations

from collections.abc import Iterable, Iterator

from .models import DocumentChunk, DocumentMetadata, ExtractedPage


class TextChunker:
    def __init__(self, chunk_size: int = 1800, overlap: int = 240, minimum_chunk_size: int = 160):
        if chunk_size <= 0 or overlap < 0 or overlap >= chunk_size:
            raise ValueError("Require chunk_size > overlap >= 0")
        if minimum_chunk_size <= 0 or minimum_chunk_size > chunk_size:
            raise ValueError("minimum_chunk_size must be in 1..chunk_size")
        self.chunk_size = chunk_size
        self.overlap = overlap
        self.minimum_chunk_size = minimum_chunk_size

    def chunk_pages(self, pages: Iterable[ExtractedPage], metadata: DocumentMetadata) -> Iterator[DocumentChunk]:
        buffer = ""
        page_spans: list[tuple[int, int, int]] = []
        chunk_index = 0

        def append_page(page: ExtractedPage) -> None:
            nonlocal buffer
            if not page.text:
                return
            prefix = "\n\n" if buffer else ""
            start = len(buffer) + len(prefix)
            buffer += prefix + page.text
            page_spans.append((start, len(buffer), page.page_number))

        def cut(size: int) -> tuple[str, int, list[tuple[int, int, int]]]:
            nonlocal buffer, page_spans
            end = self._boundary(buffer, size, self.minimum_chunk_size)
            body = buffer[:end].strip()
            covered = [page for start, stop, page in page_spans if start < end and stop > 0]
            retained_start = max(0, end - self.overlap)
            buffer = buffer[retained_start:]
            page_spans = [(max(0, start - retained_start), stop - retained_start, page)
                          for start, stop, page in page_spans if stop > retained_start]
            return body, end, [(min(covered), max(covered))] if covered else []

        for page in pages:
            append_page(page)
            while len(buffer) > self.chunk_size:
                body, _, covered = cut(self.chunk_size)
                if body and covered:
                    yield self._make_chunk(metadata, chunk_index, covered[0], body)
                    chunk_index += 1

        while buffer.strip():
            if len(buffer) <= self.chunk_size:
                end = len(buffer)
                body = buffer.strip()
                covered_pages = [page for start, stop, page in page_spans if start < end and stop > 0]
                if body and covered_pages:
                    yield self._make_chunk(metadata, chunk_index, (min(covered_pages), max(covered_pages)), body)
                break
            body, _, covered = cut(self.chunk_size)
            if body and covered:
                yield self._make_chunk(metadata, chunk_index, covered[0], body)
                chunk_index += 1

    @staticmethod
    def _boundary(text: str, target: int, minimum: int) -> int:
        lower = max(minimum, target // 2)
        for separator in ("\n\n", "\n", ". ", "; ", " "):
            position = text.rfind(separator, lower, target)
            if position >= lower:
                return position + len(separator)
        return target

    @staticmethod
    def _make_chunk(metadata: DocumentMetadata, index: int, pages: tuple[int, int], text: str) -> DocumentChunk:
        return DocumentChunk(document_id=metadata.document_id, organization_id=metadata.organization_id,
                             machine_id=metadata.machine_id, document_type=metadata.document_type,
                             document_name=metadata.document_name, chunk_index=index,
                             page_start=pages[0], page_end=pages[1], text=text,
                             metadata=metadata.attributes)
