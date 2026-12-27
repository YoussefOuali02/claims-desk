"""The policy wording. The model receives all of it; clause text shown to the handler comes from here."""

import re
from functools import cache
from importlib import resources


@cache
def text() -> str:
    return resources.files("claimsai").joinpath("policy.md").read_text(encoding="utf-8")


@cache
def clauses() -> dict[str, str]:
    """Clause number to its wording, in the order of the document."""
    found = re.findall(r"^\*\*(\d+\.\d+) (.+?)\*\* *(.+)$", text(), flags=re.MULTILINE)
    return {number: f"{title} {body.strip()}" for number, title, body in found}
