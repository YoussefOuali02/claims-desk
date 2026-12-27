"""Makes a file small enough to send, or says that it cannot be opened."""

import io

from PIL import Image, ImageOps
from pypdf import PdfReader, PdfWriter

LONG_EDGE = 1568
PDF_PAGES = 10
MAX_PIXELS = 16_000_000
"""How many pixels may be held in memory at once. A file of a few hundred kilobytes can unpack to far more
than the service has."""


class Unreadable(Exception):
    pass


def image(data: bytes) -> bytes:
    """Any accepted picture as an upright JPEG whose long edge is at most 1568 pixels."""
    try:
        picture = Image.open(io.BytesIO(data))  # reads the size only, nothing is decoded yet
        if picture.format == "JPEG" and not picture.info.get("progressive"):
            picture.draft("RGB", (LONG_EDGE, LONG_EDGE))  # decode a camera photo at a fraction of its size
        if picture.width * picture.height > MAX_PIXELS:
            raise Unreadable(f"the picture is too large: {picture.width} by {picture.height} pixels")
        if picture.mode not in ("RGB", "RGBA", "L"):
            picture = picture.convert("RGBA")
        picture.thumbnail((LONG_EDGE, LONG_EDGE))  # shrink first, so that the copies below are small
        picture = ImageOps.exif_transpose(picture).convert("RGBA")
    except Unreadable:
        raise
    except Exception as error:  # Pillow raises many kinds; all mean the picture cannot be used
        raise Unreadable(str(error)) from error
    flat = Image.new("RGB", picture.size, "white")
    flat.paste(picture, mask=picture.getchannel("A"))
    out = io.BytesIO()
    flat.save(out, "JPEG", quality=85)
    return out.getvalue()


def pdf(data: bytes) -> tuple[bytes, int, int]:
    """The PDF cut to its first ten pages, with how many are sent and how many it has."""
    try:
        document = PdfReader(io.BytesIO(data))
        # A PDF can forbid copying and still open for anyone. Only one that asks for a password stays shut.
        locked = document.is_encrypted
        if locked and not document.decrypt(""):
            raise Unreadable("the PDF is locked with a password")
        total = len(document.pages)
        if total == 0:
            raise Unreadable("the PDF has no pages")
        if total <= PDF_PAGES and not locked:
            return data, total, total
        first = PdfWriter()  # an open copy, of at most the first ten pages
        for page in document.pages[:PDF_PAGES]:
            first.add_page(page)
        out = io.BytesIO()
        first.write(out)
    except Unreadable:
        raise
    except Exception as error:  # a damaged PDF can fail in many ways
        raise Unreadable(str(error)) from error
    return out.getvalue(), min(total, PDF_PAGES), total
