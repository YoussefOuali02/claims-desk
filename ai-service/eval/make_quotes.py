"""Builds the files that are made up rather than photographed, from each claim.json:

- the repair quotes, from the expected total, currency and date, so the PDF and the answer cannot disagree;
- the two files that cannot be read (a damaged one and one that is nearly black);
- CLAIMS.md, the list to check the expected answers against.

Run again after editing a claim.json:  .venv/bin/python eval/make_quotes.py
"""

import io
import json
import random
from datetime import date
from pathlib import Path

from PIL import Image
from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas

EVAL = Path(__file__).parent


def quote(path: Path, facts: dict, work: str, note: str | None, number: int, firm: str = "Sample Repairs Ltd") -> None:
    total, currency = facts["quoteTotal"], facts["currency"]
    money = f"€{total:,.2f}" if currency == "EUR" else f"{currency} {total:,.2f}"
    day = date.fromisoformat(facts["quoteDate"])
    labour = round(total * 0.6, 2)

    page = canvas.Canvas(str(path), pagesize=A4, invariant=1)  # invariant: the same input gives the same bytes
    page.setFont("Helvetica-Bold", 18)
    page.drawString(70, 780, firm)
    page.setFont("Helvetica", 11)
    page.drawString(70, 762, "1 Example Road, Sample Town  -  made-up company, demonstration only")
    page.setFont("Helvetica-Bold", 14)
    page.drawString(70, 720, f"REPAIR QUOTE  Q-{2600 + number}")
    page.setFont("Helvetica", 11)
    page.drawString(70, 700, f"Date: {day.day} {day:%B %Y}")
    page.drawString(70, 660, work)
    page.drawString(70, 630, "Materials")
    page.drawRightString(500, 630, f"{total - labour:,.2f}")
    page.drawString(70, 612, "Labour")
    page.drawRightString(500, 612, f"{labour:,.2f}")
    page.line(70, 600, 500, 600)
    page.setFont("Helvetica-Bold", 13)
    page.drawString(70, 580, "Total to pay, tax included")
    page.drawRightString(500, 580, money)
    if note:
        page.setFont("Helvetica", 9)
        page.drawString(70, 520, note)
    page.save()


def damaged(path: Path) -> None:
    """Starts like a JPEG and then makes no sense."""
    path.write_bytes(b"\xff\xd8\xff\xe0" + bytes(random.Random(1).randrange(256) for _ in range(4000)))


def dark(path: Path) -> None:
    """A photo taken with no light at all: nearly black, with a little noise."""
    noise = random.Random(2)
    picture = Image.new("L", (800, 600))
    picture.putdata([noise.randrange(0, 6) for _ in range(800 * 600)])
    out = io.BytesIO()
    picture.save(out, "JPEG", quality=70)
    path.write_bytes(out.getvalue())


def main() -> None:
    rows = []
    for claim in sorted((EVAL / "claims").glob("*/claim.json")):
        data = json.loads(claim.read_text(encoding="utf-8"))
        number = int(claim.parent.name)
        quotes = [(name, facts) for name, facts in data["expected"]["files"].items()
                  if facts["kind"] == "REPAIR_QUOTE"]
        for index, (name, facts) in enumerate(quotes):
            # A claim with several quotes says under "quotes" who wrote each one and for what work.
            own = data.get("quotes", {}).get(name, {})
            quote(claim.parent / name, facts, own.get("work", data.get("quoteWork")), data.get("quoteNote"),
                  number + 100 * index, **({"firm": own["firm"]} if "firm" in own else {}))
        if "broken-photo.jpg" in data["expected"]["files"]:
            damaged(claim.parent / "broken-photo.jpg")
        if "dark-photo.jpg" in data["expected"]["files"]:
            dark(claim.parent / "dark-photo.jpg")

        expected = data["expected"]
        files = []
        for name, facts in expected["files"].items():
            money = f" {facts['currency']} {facts['quoteTotal']} dated {facts['quoteDate']}" if "quoteTotal" in facts else ""
            files.append(f"{name} ({facts['kind'].replace('_', ' ').lower()}{money})")
        rows.append(f"| {claim.parent.name} | {data['split']} | {data['description']} | {data['claimedAmount']} | "
                    f"{data['incidentDate']} / {data['filedOn']} | {'; '.join(files)} | "
                    f"{', '.join(expected['flags']) or '-'} | **{expected['verdict']}** {expected['clause']} |")

    (EVAL / "CLAIMS.md").write_text(
        "# Test claims and expected answers\n\nAll made up. `tune` claims may be used to improve the prompts; "
        "`held-out` claims are only for the final score. Edit a `claim.json`, then run `make_quotes.py`.\n\n"
        "| # | Split | Description | Claimed € | Happened / filed | Files | Flags | Expected |\n"
        "|---|---|---|---|---|---|---|---|\n" + "\n".join(rows) + "\n", encoding="utf-8")
    print(f"{len(rows)} claims")


if __name__ == "__main__":
    main()
