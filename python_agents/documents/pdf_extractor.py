from __future__ import annotations

import re
from pathlib import Path
from typing import Iterator

from .models import ExtractedPage


class PDFProcessingError(Exception):
    """Base error for unsupported or unreadable PDFs."""


class CorruptPDFError(PDFProcessingError):
    pass


class OCRRequiredError(PDFProcessingError):
    def __init__(self, pages: list[int]):
        self.pages = pages
        super().__init__(f"PDF contains no meaningful selectable text; OCR is required (pages: {pages})")


class PDFTextExtractor:
    def __init__(self, minimum_meaningful_characters: int = 20, max_file_bytes: int = 100 * 1024 * 1024):
        if minimum_meaningful_characters <= 0 or max_file_bytes <= 0:
            raise ValueError("PDF extraction limits must be positive")
        self.minimum_meaningful_characters = minimum_meaningful_characters
        self.max_file_bytes = max_file_bytes

    def iter_pages(self, source: str | Path) -> Iterator[ExtractedPage]:
        try:
            import pymupdf
        except ModuleNotFoundError as exc:
            raise RuntimeError("Install the PDF dependency with: pip install -r requirements.txt") from exc

        path = Path(source)
        if path.suffix.lower() != ".pdf":
            raise PDFProcessingError("Only PDF documents are supported")
        if not path.is_file():
            raise PDFProcessingError("PDF source file does not exist")
        if path.stat().st_size > self.max_file_bytes:
            raise PDFProcessingError(f"PDF exceeds the configured {self.max_file_bytes}-byte limit")

        meaningful_characters = 0
        non_text_pages: list[int] = []
        image_only_pages: list[int] = []
        try:
            document = pymupdf.open(path)
            if not document.is_pdf:
                document.close()
                raise PDFProcessingError("Source file is not a PDF")
            with document:
                if document.page_count == 0:
                    raise PDFProcessingError("PDF has no pages")
                for index, page in enumerate(document, start=1):
                    text = self._clean(page.get_text("text"))
                    meaningful_characters += sum(character.isalnum() for character in text)
                    if not text:
                        non_text_pages.append(index)
                        if page.get_images(full=True):
                            image_only_pages.append(index)
                    yield ExtractedPage(page_number=index, text=text)
        except PDFProcessingError:
            raise
        except Exception as exc:
            raise CorruptPDFError("PDF is corrupt or could not be read") from exc
        if image_only_pages:
            raise OCRRequiredError(image_only_pages)
        if meaningful_characters < self.minimum_meaningful_characters:
            raise OCRRequiredError(non_text_pages or list(range(1, index + 1)))

    @staticmethod
    def _clean(text: str) -> str:
        text = text.replace("\u00a0", " ").replace("\u00ad", "")
        text = text.replace("\r\n", "\n").replace("\r", "\n")
        lines = [re.sub(r"[\t ]+", " ", line).strip() for line in text.split("\n")]
        cleaned = "\n".join(lines)
        cleaned = re.sub(r"\n{3,}", "\n\n", cleaned)
        return cleaned.strip()
