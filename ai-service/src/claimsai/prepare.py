"""Makes a file small enough to send, or says that it cannot be opened."""

import io

from PIL import Image, ImageOps
from pypdf import PdfReader, PdfWriter

LONG_EDGE = 1568
PDF_PAGES = 10


class Unreadable(Exception):
    pass


def image(data: bytes) -> bytes:
    """Any accepted picture as an upright JPEG whose long edge is at most 1568 pixels."""
    try:
        picture = ImageOps.exif_transpose(Image.open(io.BytesIO(data))).convert("RGBA")
    except Exception as error:  # Pillow raises many kinds; all mean the picture cannot be used
        raise Unreadable(str(error)) from error
    picture.thumbnail((LONG_EDGE, LONG_EDGE))
    flat = Image.new("RGB", picture.size, "white")
    flat.paste(picture, mask=picture.getchannel("A"))
    out = io.BytesIO()
    flat.save(out, "JPEG", quality=85)
    return out.getvalue()


def pdf(data: bytes) -> tuple[bytes, int, int]:
    """The PDF cut to its first ten pages, with how many are sent and how many it has."""
    try:
        document = PdfReader(io.BytesIO(data))
        if document.is_encrypted:
            raise Unreadable("the PDF is locked with a password")
        total = len(document.pages)
        if total == 0:
            raise Unreadable("the PDF has no pages")
        if total <= PDF_PAGES:
            return data, total, total
        first = PdfWriter()
        for page in document.pages[:PDF_PAGES]:
            first.add_page(page)
        out = io.BytesIO()
        first.write(out)
    except Unreadable:
        raise
    except Exception as error:  # a damaged PDF can fail in many ways
        raise Unreadable(str(error)) from error
    return out.getvalue(), PDF_PAGES, total
