from __future__ import annotations

from typing import Literal

from pydantic import BaseModel, Field, field_validator


class VoiceItem(BaseModel):
    id: str
    name: str
    language: str


class VoicesResponse(BaseModel):
    voices: list[VoiceItem]


class TtsCreateRequest(BaseModel):
    text: str = Field(..., description="Text to synthesize into speech")
    voice_id: str = Field(..., min_length=1, max_length=128)
    language: str = Field(default="vi-VN", min_length=2, max_length=32)
    speed: float = Field(default=1.0, ge=0.5, le=2.0)

    @field_validator("text")
    @classmethod
    def validate_text_not_blank(cls, value: str) -> str:
        stripped = value.strip()
        if not stripped:
            raise ValueError("Nội dung văn bản cần đọc không được để trống.")
        return stripped

    @field_validator("voice_id")
    @classmethod
    def validate_voice_id(cls, value: str) -> str:
        stripped = value.strip()
        if not stripped:
            raise ValueError("Mã giọng đọc không hợp lệ.")
        return stripped

    @field_validator("language")
    @classmethod
    def validate_language(cls, value: str) -> str:
        stripped = value.strip()
        return stripped or "vi-VN"


class TtsCreateResponse(BaseModel):
    job_id: str
    status: Literal["queued"] = "queued"


JobStatusType = Literal["queued", "processing", "succeeded", "failed"]


class TtsJobStatusResponse(BaseModel):
    job_id: str
    status: JobStatusType
    audio_url: str | None = None
    error: str | None = None
