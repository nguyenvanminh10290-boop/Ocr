from __future__ import annotations

import asyncio
import inspect
from pathlib import Path
from typing import Protocol

from app.schemas import VoiceItem


class TtsBackendError(Exception):
    """Sanitized exception safe to surface to API callers."""


class TtsSdkUnavailableError(TtsBackendError):
    """Raised when capcut-tts-api is not installed in the Python environment."""


class TtsSynthesisProvider(Protocol):
    async def list_voices(self, language: str) -> list[VoiceItem]:
        ...

    async def synthesize_to_file(
        self,
        text: str,
        voice_id: str,
        language: str,
        output_path: Path,
        timeout_seconds: int,
        speed: float = 1.0,
    ) -> Path:
        ...


def sanitize_sdk_error(exc: Exception) -> str:
    msg = str(exc).lower()
    if "not installed" in msg or "capcut_tts_api" in msg:
        return "Dịch vụ TTS chưa được cài đặt SDK capcut-tts-api trên máy chủ."
    if "timeout" in msg or "timed out" in msg:
        return "Quá thời gian chờ phản hồi từ hệ thống giọng đọc. Vui lòng thử lại."
    if "voice" in msg and ("not found" in msg or "invalid" in msg or "unknown" in msg or "resolve" in msg):
        return "Giọng đọc đã chọn hiện không khả dụng hoặc không tồn tại trong danh mục."
    if "429" in msg or "rate" in msg or "limit" in msg:
        return "Hệ thống giọng đọc đang quá tải tạm thời. Vui lòng thử lại sau."
    if "network" in msg or "connection" in msg or "ssl" in msg:
        return "Máy chủ không thể kết nối tới dịch vụ tạo giọng đọc lúc này."
    return "Không thể tạo file giọng đọc cho nội dung này. Vui lòng thử lại hoặc đổi giọng khác."


class CapCutSdkProvider:
    """
    Async wrapper around K07VN/capcut-tts-api (`CapCutClient`).
    All blocking SDK network/file operations run inside `asyncio.to_thread`
    so FastAPI's event loop is never blocked.
    """

    def __init__(self, sdk_timeout_seconds: int = 60) -> None:
        self._sdk_timeout_seconds = max(10, sdk_timeout_seconds)

    def _create_client(self):
        try:
            from capcut_tts_api import CapCutClient
        except ImportError as exc:
            raise TtsSdkUnavailableError(
                "Thư viện capcut-tts-api chưa được cài đặt trên máy chủ."
            ) from exc
        return CapCutClient(timeout=self._sdk_timeout_seconds)

    async def list_voices(self, language: str) -> list[VoiceItem]:
        return await asyncio.to_thread(self._list_voices_sync, language)

    def _list_voices_sync(self, language: str) -> list[VoiceItem]:
        client = self._create_client()
        lang_arg = language.strip() or "vi-VN"

        try:
            raw_items = client.list_voices(lang=lang_arg)
        except TypeError:
            raw_items = client.list_voices()

        voices: list[VoiceItem] = []
        seen_ids: set[str] = set()
        target_prefix = lang_arg.split("-")[0].lower()

        for item in raw_items or []:
            voice_id = (
                getattr(item, "voice_type", None)
                or getattr(item, "resource_id", None)
                or (item.get("voice_type") if isinstance(item, dict) else None)
                or (item.get("resource_id") if isinstance(item, dict) else None)
                or ""
            )
            voice_id = str(voice_id).strip()
            if not voice_id or voice_id in seen_ids:
                continue

            display_name = (
                getattr(item, "display_name", None)
                or (item.get("display_name") if isinstance(item, dict) else None)
                or voice_id
            )
            item_lang = (
                getattr(item, "lang", None)
                or getattr(item, "language", None)
                or (item.get("lang") if isinstance(item, dict) else None)
                or (item.get("language") if isinstance(item, dict) else None)
                or lang_arg
            )

            item_lang_str = str(item_lang).strip() or lang_arg
            if lang_arg and target_prefix:
                normalized_item_prefix = item_lang_str.split("-")[0].lower()
                if normalized_item_prefix and normalized_item_prefix != target_prefix:
                    continue

            seen_ids.add(voice_id)
            voices.append(
                VoiceItem(
                    id=voice_id,
                    name=str(display_name).strip() or voice_id,
                    language=item_lang_str,
                )
            )
        return voices

    async def synthesize_to_file(
        self,
        text: str,
        voice_id: str,
        language: str,
        output_path: Path,
        timeout_seconds: int,
        speed: float = 1.0,
    ) -> Path:
        return await asyncio.wait_for(
            asyncio.to_thread(
                self._synthesize_sync,
                text,
                voice_id,
                output_path,
                timeout_seconds,
                speed,
            ),
            timeout=timeout_seconds + 5,
        )

    def _synthesize_sync(
        self,
        text: str,
        voice_id: str,
        output_path: Path,
        timeout_seconds: int,
        speed: float = 1.0,
    ) -> Path:
        client = self._create_client()
        output_path.parent.mkdir(parents=True, exist_ok=True)

        resolved_voice = voice_id
        try:
            voice_type, _resource_id = client.resolve_voice(voice_id)
            if voice_type:
                resolved_voice = str(voice_type)
        except Exception as exc:
            raise TtsBackendError(
                "Giọng đọc đã chọn không hợp lệ hoặc không được hỗ trợ trên máy chủ."
            ) from exc

        sig = inspect.signature(client.generate_speech)
        kwargs: dict[str, object] = {}
        if "voice" in sig.parameters:
            kwargs["voice"] = resolved_voice
        elif "voice_type" in sig.parameters:
            kwargs["voice_type"] = resolved_voice
        if "timeout" in sig.parameters:
            kwargs["timeout"] = timeout_seconds
        if abs(speed - 1.0) > 0.01:
            for param_name in ("speed", "speech_rate", "rate"):
                if param_name in sig.parameters:
                    kwargs[param_name] = speed
                    break

        result = client.generate_speech(text, **kwargs)
        downloaded = client.download_tts_audio(result, str(output_path))
        final_path = Path(downloaded) if downloaded else output_path
        if not final_path.exists() or final_path.stat().st_size == 0:
            raise TtsBackendError("File âm thanh trả về bị rỗng.")
        return final_path
