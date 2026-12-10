from __future__ import annotations

import secrets
from functools import lru_cache
from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    host: str = "0.0.0.0"
    port: int = 8000
    public_base_url: str = ""
    audio_storage_dir: Path = Path("./storage/audio")
    audio_signing_secret: str = Field(default_factory=lambda: secrets.token_hex(32))
    audio_url_ttl_seconds: int = 900
    capcut_timeout_seconds: int = 60
    tts_generation_timeout_seconds: int = 120
    max_text_length: int = 2000
    max_concurrent_jobs: int = 5
    job_ttl_seconds: int = 3600
    rate_limit_requests: int = 240
    rate_limit_window_seconds: int = 60


@lru_cache
def get_settings() -> Settings:
    settings = Settings()
    settings.audio_storage_dir.mkdir(parents=True, exist_ok=True)
    return settings
