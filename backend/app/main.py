from __future__ import annotations

import logging
import time
from contextlib import asynccontextmanager
from typing import Annotated

from fastapi import Depends, FastAPI, HTTPException, Query, Request, status
from fastapi.responses import FileResponse

from app.capcut_service import CapCutSdkProvider, TtsSdkUnavailableError, TtsSynthesisProvider, sanitize_sdk_error
from app.config import Settings, get_settings
from app.job_manager import TtsJobManager
from app.schemas import (
    TtsCreateRequest,
    TtsCreateResponse,
    TtsJobStatusResponse,
    VoicesResponse,
)
from app.security import (
    SlidingWindowRateLimiter,
    safe_audio_path,
    sign_audio_token,
    validate_job_id,
    verify_audio_signature,
)

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s %(levelname)s %(name)s %(message)s",
)
logger = logging.getLogger("hansub.tts.api")


def create_app(
    settings: Settings | None = None,
    provider: TtsSynthesisProvider | None = None,
) -> FastAPI:
    app_settings = settings or get_settings()
    app_settings.audio_storage_dir.mkdir(parents=True, exist_ok=True)
    tts_provider = provider or CapCutSdkProvider(
        sdk_timeout_seconds=app_settings.capcut_timeout_seconds
    )
    job_manager = TtsJobManager(
        provider=tts_provider,
        storage_dir=app_settings.audio_storage_dir,
        generation_timeout_seconds=app_settings.tts_generation_timeout_seconds,
        max_concurrent_jobs=app_settings.max_concurrent_jobs,
        job_ttl_seconds=app_settings.job_ttl_seconds,
    )
    rate_limiter = SlidingWindowRateLimiter(
        max_requests=app_settings.rate_limit_requests,
        window_seconds=app_settings.rate_limit_window_seconds,
    )

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        yield
        await job_manager.shutdown()

    app = FastAPI(
        title="HanSub AI Dubbing Backend",
        version="0.1.0",
        lifespan=lifespan,
    )

    async def enforce_rate_limit(request: Request) -> None:
        await rate_limiter.check(request)

    def build_signed_audio_url(request: Request, job_id: str) -> str:
        expires_at = int(time.time()) + app_settings.audio_url_ttl_seconds
        sig = sign_audio_token(job_id, expires_at, app_settings.audio_signing_secret)
        if app_settings.public_base_url.strip():
            base = app_settings.public_base_url.rstrip("/")
        else:
            base = str(request.base_url).rstrip("/")
        return f"{base}/api/v1/tts/{job_id}/audio?expires={expires_at}&sig={sig}"

    @app.get("/health")
    async def health():
        return {"status": "ok"}

    @app.get(
        "/api/v1/voices",
        response_model=VoicesResponse,
        dependencies=[Depends(enforce_rate_limit)],
    )
    async def list_voices(
        language: Annotated[str, Query(min_length=2, max_length=32)] = "vi-VN",
    ):
        try:
            voices = await tts_provider.list_voices(language)
            return VoicesResponse(voices=voices)
        except TtsSdkUnavailableError as exc:
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail=str(exc),
            ) from exc
        except Exception as exc:
            logger.warning("list_voices_error")
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=sanitize_sdk_error(exc),
            ) from exc

    @app.post(
        "/api/v1/tts",
        response_model=TtsCreateResponse,
        status_code=status.HTTP_202_ACCEPTED,
        dependencies=[Depends(enforce_rate_limit)],
    )
    async def create_tts_job(payload: TtsCreateRequest):
        if len(payload.text) > app_settings.max_text_length:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail=f"Văn bản vượt quá giới hạn {app_settings.max_text_length} ký tự.",
            )
        record = await job_manager.enqueue(
            text=payload.text,
            voice_id=payload.voice_id,
            language=payload.language,
            speed=payload.speed,
        )
        return TtsCreateResponse(job_id=record.job_id, status="queued")

    @app.get(
        "/api/v1/tts/{job_id}",
        response_model=TtsJobStatusResponse,
        dependencies=[Depends(enforce_rate_limit)],
    )
    async def get_tts_job_status(job_id: str, request: Request):
        valid_id = validate_job_id(job_id)
        record = await job_manager.get(valid_id)
        if record is None:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Không tìm thấy tác vụ lồng tiếng hoặc tác vụ đã hết hạn.",
            )

        audio_url: str | None = None
        if record.status == "succeeded" and record.audio_path and record.audio_path.exists():
            audio_url = build_signed_audio_url(request, record.job_id)

        return TtsJobStatusResponse(
            job_id=record.job_id,
            status=record.status,
            audio_url=audio_url,
            error=record.error,
        )

    @app.get("/api/v1/tts/{job_id}/audio")
    async def stream_tts_audio(
        job_id: str,
        expires: Annotated[int, Query(gt=0)],
        sig: Annotated[str, Query(min_length=32, max_length=128)],
    ):
        valid_id = validate_job_id(job_id)
        if not verify_audio_signature(
            valid_id,
            expires,
            sig,
            app_settings.audio_signing_secret,
        ):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Liên kết âm thanh không hợp lệ hoặc đã hết hạn.",
            )

        record = await job_manager.get(valid_id)
        if record is None or record.status != "succeeded":
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Tệp âm thanh chưa sẵn sàng hoặc đã hết hạn.",
            )

        audio_path = safe_audio_path(app_settings.audio_storage_dir, valid_id)
        if not audio_path.exists():
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Tệp âm thanh không tồn tại.",
            )

        return FileResponse(
            path=audio_path,
            media_type="audio/mpeg",
            filename=f"hansub_{valid_id}.mp3",
            headers={"Cache-Control": "private, no-store"},
        )

    return app


app = create_app()
