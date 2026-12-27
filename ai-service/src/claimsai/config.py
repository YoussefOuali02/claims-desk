"""Everything the service takes from its environment."""

from collections.abc import Mapping
from dataclasses import dataclass, field

MODES = ("claude", "gemini", "fake", "off")
DEFAULT_MODELS = {"gemini": "gemini-3.5-flash-lite"}


@dataclass(frozen=True)
class Settings:
    kafka: str
    database: str
    claims_url: str
    service_token: str
    mode: str
    model: str
    gemini_key: str = field(default="", repr=False)

    @classmethod
    def from_environment(cls, environment: Mapping[str, str]) -> "Settings":
        gemini_key = environment.get("GEMINI_API_KEY", "")
        mode = environment.get("AI_MODE") or ("claude" if environment.get("ANTHROPIC_API_KEY")
                                              else "gemini" if gemini_key else "off")
        if mode not in MODES:
            raise ValueError(f"AI_MODE must be one of {', '.join(MODES)} or empty, not {mode!r}")
        if mode == "gemini" and not gemini_key:
            raise ValueError("AI_MODE=gemini needs GEMINI_API_KEY")
        return cls(
            kafka=environment.get("KAFKA_BOOTSTRAP") or "localhost:9092",
            # A libpq connection string. The password comes from PGPASSWORD.
            database=environment.get("DATABASE_URL") or "host=localhost port=5433 dbname=claimsdesk user=ai",
            claims_url=environment.get("CLAIMS_URL") or "http://localhost:8080",
            service_token=environment.get("SERVICE_TOKEN", ""),
            mode=mode,
            model=environment.get("AI_MODEL") or DEFAULT_MODELS.get(mode, "claude-opus-5-6"),
            gemini_key=gemini_key,
        )
