from __future__ import annotations

import asyncio
import time
from pathlib import Path
from urllib.parse import urlparse

from fastapi.testclient import TestClient

from app.capcut_service import TtsBackendError
from app.config import Settings
from app.main import create_app
from app.schemas import VoiceItem


class FakeTtsProvider:
    def __init__(self, delay_seconds: float = 0.05, should_fail: bool = False) -> None:
        self.delay_seconds = delay_seconds
        self.should_fail = should_fail

    async def list_voices(self, language: str) -> list[VoiceItem]:
        return [
            VoiceItem(
                id="BV421_vivn_streaming",
                name="Nhỏ Ngọt Ngào",
                language=language,
            )
        ]

    async def synthesize_to_file(
        self,
        text: str,
        voice_id: str,
        language: str,
        output_path: Path,
        timeout_seconds: int,
        speed: float = 1.0,
    ) -> Path:
        await asyncio.sleep(self.delay_seconds)
        if self.should_fail:
            raise TtsBackendError("Giọng đọc tạm thời không phản hồi.")
        output_path.parent.mkdir(parents=True, exist_ok=True)
        output_path.write_bytes(b"ID3fake-mp3-payload")
        return output_path


def _make_settings(tmp_path: Path, max_requests: int = 30) -> Settings:
    return Settings(
        audio_storage_dir=tmp_path / "audio",
        audio_signing_secret="test-secret-key-for-unit-tests-only",
        audio_url_ttl_seconds=120,
        rate_limit_requests=max_requests,
        rate_limit_window_seconds=60,
    )


def test_list_voices_returns_contract(tmp_path: Path):
    app = create_app(settings=_make_settings(tmp_path), provider=FakeTtsProvider())
    with TestClient(app) as client:
        resp = client.get("/api/v1/voices", params={"language": "vi-VN"})
        assert resp.status_code == 200
        body = resp.json()
        assert len(body["voices"]) == 1
        assert body["voices"][0]["id"] == "BV421_vivn_streaming"
        assert body["voices"][0]["language"] == "vi-VN"


def test_create_tts_rejects_empty_text(tmp_path: Path):
    app = create_app(settings=_make_settings(tmp_path), provider=FakeTtsProvider())
    with TestClient(app) as client:
        resp = client.post(
            "/api/v1/tts",
            json={"text": "   ", "voice_id": "BV421_vivn_streaming", "language": "vi-VN"},
        )
        assert resp.status_code == 422


def test_tts_job_lifecycle_succeeded_and_signed_audio(tmp_path: Path):
    app = create_app(
        settings=_make_settings(tmp_path),
        provider=FakeTtsProvider(delay_seconds=0.05),
    )
    with TestClient(app) as client:
        create_resp = client.post(
            "/api/v1/tts",
            json={
                "text": "Xin chào các bạn đang xem video ngắn!",
                "voice_id": "BV421_vivn_streaming",
                "language": "vi-VN",
            },
        )
        assert create_resp.status_code == 202
        created = create_resp.json()
        assert created["status"] == "queued"
        job_id = created["job_id"]

        final_body = None
        for _ in range(30):
            poll = client.get(f"/api/v1/tts/{job_id}")
            assert poll.status_code == 200
            final_body = poll.json()
            if final_body["status"] == "succeeded":
                break
            time.sleep(0.02)

        assert final_body is not None
        assert final_body["status"] == "succeeded"
        audio_url = final_body["audio_url"]
        assert audio_url is not None

        parsed = urlparse(audio_url)
        audio_resp = client.get(f"{parsed.path}?{parsed.query}")
        assert audio_resp.status_code == 200
        assert audio_resp.content == b"ID3fake-mp3-payload"

        # Tampered signature must be rejected
        bad_resp = client.get(f"{parsed.path}?expires=9999999999&sig={'a' * 64}")
        assert bad_resp.status_code == 403


def test_tts_job_failure_returns_safe_error(tmp_path: Path):
    app = create_app(
        settings=_make_settings(tmp_path),
        provider=FakeTtsProvider(delay_seconds=0.02, should_fail=True),
    )
    with TestClient(app) as client:
        create_resp = client.post(
            "/api/v1/tts",
            json={
                "text": "Kiểm tra trạng thái lỗi",
                "voice_id": "BV421_vivn_streaming",
                "language": "vi-VN",
            },
        )
        assert create_resp.status_code == 202
        job_id = create_resp.json()["job_id"]

        final_body = None
        for _ in range(30):
            poll = client.get(f"/api/v1/tts/{job_id}")
            final_body = poll.json()
            if final_body["status"] == "failed":
                break
            time.sleep(0.02)

        assert final_body is not None
        assert final_body["status"] == "failed"
        assert final_body["audio_url"] is None
        assert "Giọng đọc" in final_body["error"]


def test_rate_limit_enforced(tmp_path: Path):
    app = create_app(
        settings=_make_settings(tmp_path, max_requests=2),
        provider=FakeTtsProvider(),
    )
    with TestClient(app) as client:
        assert client.get("/api/v1/voices").status_code == 200
        assert client.get("/api/v1/voices").status_code == 200
        assert client.get("/api/v1/voices").status_code == 429


def test_create_tts_validates_speed_bounds(tmp_path: Path):
    app = create_app(settings=_make_settings(tmp_path), provider=FakeTtsProvider())
    with TestClient(app) as client:
        ok_resp = client.post(
            "/api/v1/tts",
            json={
                "text": "Đọc nhanh hơn một chút.",
                "voice_id": "BV421_vivn_streaming",
                "language": "vi-VN",
                "speed": 1.35,
            },
        )
        assert ok_resp.status_code == 202

        bad_resp = client.post(
            "/api/v1/tts",
            json={
                "text": "Tốc độ không hợp lệ.",
                "voice_id": "BV421_vivn_streaming",
                "language": "vi-VN",
                "speed": 3.5,
            },
        )
        assert bad_resp.status_code == 422
