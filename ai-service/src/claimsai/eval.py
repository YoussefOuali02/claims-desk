"""Scores the reading against the test claims in eval/claims, through the same steps as the service.

    python -m claimsai.eval --split tune --yes
"""

import argparse
import asyncio
import json
import os
import sys
import time
from dataclasses import dataclass
from datetime import date
from pathlib import Path

from claimsai import claude, gemini
from claimsai.contract import ReadingRequest
from claimsai.fake import FakeReader
from claimsai.pipeline import Pipeline
from claimsai.score import Outcome, markdown, score

EVAL = Path(__file__).resolve().parents[2] / "eval"
CLAIMS = EVAL / "claims"
TYPES = {".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png", ".pdf": "application/pdf"}
# Dollars per million tokens, input and output, as published on 2026-12-10.
PRICES = {"claude-opus-5-6": (4, 20), "claude-opus-5-5": (4, 20), "claude-opus-5": (5, 25),
          "claude-opus-4-8": (5, 25), "claude-sonnet-5-6": (2, 10), "claude-sonnet-5-5": (2, 10),
          "claude-sonnet-5": (2, 10), "claude-haiku-5-5": (0.10, 0.50), "claude-fable-5-2": (8, 40)}


@dataclass
class Case:
    name: str
    data: dict
    files: list[Path]

    @property
    def split(self) -> str:
        return self.data["split"]

    @property
    def expected(self) -> dict:
        return self.data["expected"]

    def request(self, ids: dict[Path, int]) -> ReadingRequest:
        fields = ("incidentDate", "filedOn", "claimedAmount", "description", "messages")
        return ReadingRequest.model_validate(
            {field: self.data[field] for field in fields}
            | {"requestId": self.name, "claimId": int(self.name), "reading": 1,
               "files": [{"id": ids[path], "name": path.name, "contentType": TYPES[path.suffix]}
                         for path in self.files]})


def load(folder: Path) -> list[Case]:
    cases = []
    for claim in sorted(folder.glob("*/claim.json")):
        data = json.loads(claim.read_text(encoding="utf-8"))
        cases.append(Case(claim.parent.name, data, [(claim.parent / name).resolve() for name in data["files"]]))
    return cases


class _Memory:
    """The store of one run: a photo used by several claims is read, and paid for, once."""

    def __init__(self):
        self.facts = {}

    async def start(self, request_id):
        return 1

    async def result(self, request_id):
        return None

    async def save_result(self, request_id, payload):
        pass

    async def file_facts(self, file_id, reader):
        return self.facts.get((file_id, reader))

    async def save_file_facts(self, file_id, reader, facts):
        self.facts[(file_id, reader)] = facts


class _LocalFiles:
    def __init__(self, ids: dict[Path, int]):
        self.paths = {number: path for path, number in ids.items()}

    async def download(self, claim_id, file_id):
        return self.paths[file_id].read_bytes()


def _numbered(cases: list[Case]) -> dict[Path, int]:
    paths = dict.fromkeys(path for case in cases for path in case.files)
    return {path: number for number, path in enumerate(paths, start=1)}


async def run(cases: list[Case], reader) -> list[Outcome]:
    ids = _numbered(cases)
    pipeline = Pipeline(reader, _Memory(), _LocalFiles(ids))
    outcomes = []
    for case in cases:
        answer = json.loads(await pipeline.answer(case.request(ids)))
        outcomes.append(Outcome(case=case.name, expected=case.expected,
                                names={ids[path]: path.name for path in case.files},
                                result=answer["result"], failure=answer["failure"]))
        print(f"{case.name}: {answer['status']}", file=sys.stderr)
    return outcomes


def main(arguments: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Score the reading against the test claims.")
    parser.add_argument("--split", choices=("tune", "held-out", "all"), default="tune")
    parser.add_argument("--model", default=os.environ.get("AI_MODEL") or "claude-opus-5-6",
                        help='a model id, or "fake" to try the harness for free')
    parser.add_argument("--yes", action="store_true", help="agree to the calls to the model")
    parser.add_argument("--out", type=Path, default=EVAL / "results")
    options = parser.parse_args(arguments)
    cases = [case for case in load(CLAIMS) if options.split in ("all", case.split)]
    return asyncio.run(_scored(cases, options))


def cost_of(model: str, usage) -> float | None:
    """Dollars for one call, or None if a price is not known. After a fallback the response lists every
    attempt, declined ones too, each at its own model's price. Not every declined attempt is billed, so
    the figure can be a little high, never low."""
    total = 0.0
    for attempt in getattr(usage, "iterations", None) or [usage]:
        price = PRICES.get(getattr(attempt, "model", None) or model)
        if price is None:
            return None
        total += (attempt.input_tokens * price[0] + attempt.output_tokens * price[1]) / 1_000_000
    return total


async def _scored(cases: list[Case], options) -> int:
    spent: list[float | None] = []

    def count(model, usage):
        spent.append(cost_of(model, usage))

    if options.model == "fake":
        reader = FakeReader()
    else:
        free_tier = options.model.startswith("gemini")
        if not options.yes:
            calls = len(_numbered(cases)) + len(cases)
            kind = "calls (no charge on a free-tier key)" if free_tier else "paid calls"
            print(f"This makes about {calls} {kind} to {options.model}. Run again with --yes to go ahead.")
            return 2
        key = os.environ.get("GEMINI_API_KEY", "")
        if free_tier and not key:
            print("Set GEMINI_API_KEY in your shell first.")
            return 1
        try:
            # Both look-ups are free, and fail now if the key or the model is wrong.
            if free_tier:
                client = gemini.client(key)
                await client.aio.models.get(model=options.model)
                reader = gemini.GeminiReader(client, options.model)
            else:
                client = claude.client()
                await client.models.retrieve(options.model)
                reader = claude.ClaudeReader(client, options.model, on_usage=count)
        except Exception as error:
            print(f"Cannot use {options.model} with these credentials: {error}")
            return 1

    started = time.monotonic()
    outcomes = await run(cases, reader)
    report = score(outcomes)
    cost = None if None in spent or options.model.startswith("gemini") else sum(spent)
    table = markdown(report, model=options.model, split=options.split, day=date.today().isoformat(),
                     cost=cost, seconds=time.monotonic() - started)

    options.out.mkdir(parents=True, exist_ok=True)
    name = f"{date.today().isoformat()}-{options.model}-{options.split}"
    (options.out / f"{name}.md").write_text(table, encoding="utf-8")
    (options.out / f"{name}.json").write_text(
        json.dumps(report | {"cost": cost, "results": [outcome.__dict__ for outcome in outcomes]},
                   indent=2, ensure_ascii=False, default=str), encoding="utf-8")
    print(table)
    for line in report["mismatches"]:
        print(f"- {line}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
