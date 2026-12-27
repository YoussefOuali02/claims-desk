"""How right the readings are, compared with the expected answers."""

from dataclasses import dataclass
from collections import Counter

FIELDS = ("kind", "damageType", "quoteTotal", "currency", "quoteDate")


@dataclass
class Outcome:
    case: str
    expected: dict
    names: dict[int, str]
    """File id to file name, to match the facts of the result with the expected ones."""
    result: dict | None
    failure: str | None = None


def score(outcomes: list[Outcome]) -> dict:
    verdict, clause = Counter(), Counter()
    facts = {field: Counter() for field in FIELDS}
    caught = expected_flags = false_alarms = failed = 0
    mismatches: list[str] = []

    for outcome in outcomes:
        expected, result = outcome.expected, outcome.result
        wanted = Counter(expected["flags"])
        expected_flags += sum(wanted.values())
        if result is None:
            failed += 1
            mismatches.append(f"{outcome.case}: failed: {outcome.failure}")

        for tally, name, got in [(verdict, "verdict", result and result["verdict"]),
                                 (clause, "clause", result and result["clause"]["number"])]:
            tally["of"] += 1
            tally["right"] += got == expected[name]
            if result and got != expected[name]:
                mismatches.append(f"{outcome.case}: {name} {got}, expected {expected[name]}")

        read = {outcome.names[file["fileId"]]: file for file in result["files"]} if result else {}
        for name, fields in expected["files"].items():
            for field, value in fields.items():
                got = read.get(name, {}).get(field)
                right = result is not None and _same(field, value, got)
                facts[field]["of"] += 1
                facts[field]["right"] += right
                if result and not right:
                    mismatches.append(f"{outcome.case}: {name} {field} {got}, expected {value}")

        if result:
            # A warning about the suggestion itself is not a mismatch in the claim: the verdict and the
            # clause are scored on their own.
            found = Counter(flag["code"] for flag in result["flags"] if flag["code"] != "VERDICT_CLAUSE_CONFLICT")
            caught += sum((wanted & found).values())
            false_alarms += sum((found - wanted).values())
            mismatches += [f"{outcome.case}: missed flag {code}" for code in (wanted - found).elements()]
            mismatches += [f"{outcome.case}: false alarm {code}" for code in (found - wanted).elements()]

    def tally(counter: Counter) -> dict:
        return {"right": counter["right"], "of": counter["of"]}

    return {"claims": len(outcomes), "failed": failed, "verdict": tally(verdict), "clause": tally(clause),
            "facts": {field: tally(counter) for field, counter in facts.items() if counter["of"]},
            "flags": {"caught": caught, "of": expected_flags, "falseAlarms": false_alarms},
            "mismatches": mismatches}


def _same(field: str, expected, got) -> bool:
    if expected is None or got is None:
        return expected is got
    if field == "quoteTotal":
        return float(expected) == float(got)
    if field == "currency":
        return expected.upper() == got.upper()
    return expected == got


def markdown(report: dict, *, model: str, split: str, day: str, cost: float | None, seconds: float) -> str:
    def of(tally: dict) -> str:
        return f"{tally['right']} of {tally['of']}"

    rows = [("Verdict", of(report["verdict"])), ("Policy clause", of(report["clause"]))]
    rows += [(f"Fact: {field}", of(tally)) for field, tally in report["facts"].items()]
    flags = report["flags"]
    rows += [("Mismatch flags caught", f"{flags['caught']} of {flags['of']}"),
             ("False alarms", str(flags["falseAlarms"])),
             ("Claims that could not be read", str(report["failed"])),
             ("Time", f"{seconds:.0f} s, {seconds / report['claims']:.1f} s per claim"),
             ("Cost", "not known" if cost is None else f"${cost:.2f}, ${cost / report['claims']:.3f} per claim")]
    table = "\n".join(f"| {name} | {value} |" for name, value in rows)
    return f"Model `{model}`, {report['claims']} claims ({split}), {day}.\n\n| Measure | Result |\n|---|---|\n{table}\n"
