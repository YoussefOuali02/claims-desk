import io

import pytest
from PIL import Image
from pypdf import PdfReader, PdfWriter

from claimsai import prepare


def image(size, mode="RGB", format="JPEG") -> bytes:
    out = io.BytesIO()
    Image.new(mode, size, "white" if mode == "RGB" else (0, 0, 0, 0)).save(out, format)
    return out.getvalue()


def image_of(size, mode, format, **options) -> bytes:
    out = io.BytesIO()
    Image.new(mode, size, 255).save(out, format, **options)
    return out.getvalue()


def pdf(pages: int) -> bytes:
    writer = PdfWriter()
    for _ in range(pages):
        writer.add_blank_page(width=200, height=200)
    out = io.BytesIO()
    writer.write(out)
    return out.getvalue()


def test_a_large_image_is_shrunk():
    data = prepare.image(image((4000, 3000)))

    assert Image.open(io.BytesIO(data)).size == (1568, 1176)


def test_a_small_image_keeps_its_size_and_becomes_jpeg():
    result = Image.open(io.BytesIO(prepare.image(image((300, 200), mode="RGBA", format="PNG"))))

    assert (result.format, result.size) == ("JPEG", (300, 200))
    assert result.getpixel((10, 10)) == (255, 255, 255)  # see-through turns white, not black


def test_a_long_pdf_is_cut_to_ten_pages():
    data, read, total = prepare.pdf(pdf(14))

    assert (read, total) == (10, 14)
    assert len(PdfReader(io.BytesIO(data)).pages) == 10


def test_a_short_pdf_is_sent_as_it_is():
    original = pdf(2)

    assert prepare.pdf(original) == (original, 2, 2)


@pytest.mark.parametrize("function, data", [(prepare.image, b"\xff\xd8\xff nothing else"),
                                           (prepare.pdf, b"%PDF-1.7\nnothing else")])
def test_a_broken_file_is_reported_as_unreadable(function, data):
    with pytest.raises(prepare.Unreadable):
        function(data)


def test_a_locked_pdf_is_unreadable():
    writer = PdfWriter()
    writer.add_blank_page(width=200, height=200)
    writer.encrypt("secret", algorithm="RC4-128")
    out = io.BytesIO()
    writer.write(out)

    with pytest.raises(prepare.Unreadable):
        prepare.pdf(out.getvalue())


def test_a_picture_with_too_many_pixels_is_refused():
    huge = image_of((8000, 7000), "L", "PNG")  # 56 million pixels in a few hundred kilobytes

    with pytest.raises(prepare.Unreadable, match="too large"):
        prepare.image(huge)


def test_a_very_large_photo_from_a_camera_is_still_read():
    photo = image_of((12000, 9000), "L", "JPEG")  # a JPEG can be decoded at a fraction of its size

    assert Image.open(io.BytesIO(prepare.image(photo))).size == (1568, 1176)


def test_a_very_large_progressive_jpeg_is_refused():
    photo = image_of((8000, 7000), "L", "JPEG", progressive=True)  # needs the whole picture in memory

    with pytest.raises(prepare.Unreadable, match="too large"):
        prepare.image(photo)


def test_a_photo_taken_sideways_is_turned_upright():
    out = io.BytesIO()
    exif = Image.Exif()
    exif[274] = 6  # orientation: turn a quarter
    Image.new("RGB", (4000, 3000), "white").save(out, "JPEG", exif=exif)

    assert Image.open(io.BytesIO(prepare.image(out.getvalue()))).size == (1176, 1568)


def locked(pages: int, password: str, algorithm: str) -> bytes:
    """A PDF that may not be copied or changed. With an empty password, anyone can open it."""
    writer = PdfWriter()
    for _ in range(pages):
        writer.add_blank_page(width=200, height=200)
    writer.encrypt(password, owner_password="owner-only", algorithm=algorithm)
    out = io.BytesIO()
    writer.write(out)
    return out.getvalue()


@pytest.mark.parametrize("algorithm", ["RC4-128", "AES-256"])
@pytest.mark.parametrize("pages, sent", [(2, 2), (14, 10)])
def test_a_copy_protected_pdf_that_opens_without_a_password_is_read(algorithm, pages, sent):
    data, read, total = prepare.pdf(locked(pages, "", algorithm))

    assert (read, total) == (sent, pages)
    document = PdfReader(io.BytesIO(data))
    assert not document.is_encrypted  # the model service takes no locked file
    assert len(document.pages) == sent
