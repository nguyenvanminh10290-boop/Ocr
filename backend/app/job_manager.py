from __future__ import annotations

import asyncio
import logging
import time
import uuid
from dataclasses import dataclass, field
from pathlib import Path

from app.capcut_service import (
    TtsBackendError,
    TtsSdkUnavailableError,
    TtsSynthesisProvider,
    sanitize_sdk_error,
)
from app.schemas import JobStatusType
from app.security import safe_audio_path

logger = logging.getLogger("hansub.tts.jobs")


@dataclass
class TtsJobRecord:
    job_id: str
    voice_id: str
    language: str
    speed: float = 1.0
    status: JobStatusType = "queued"
    audio_path: Path | None = None
    error: str | None = None
    created_at: float = field(default_factory=time.time)
    updated_at: float = field(default_factory=time.time)


class TtsJobManager:
    def __init__(
        self,
        provider: TtsSynthesisProvider,
        storage_dir: Path,
        generation_timeout_seconds: int = 120,
        max_concurrent_jobs: int = 4,
        job_ttl_seconds: int = 3600,
    ) -> None:
        self._provider = provider
        self._storage_dir = storage_dir
        self._generation_timeout_seconds = max(15, generation_timeout_seconds)
        self._semaphore = asyncio.Semaphore(max(1, max_concurrent_jobs))
        self._job_ttl_seconds = max(60, job_ttl_seconds)
        self._jobs: dict[str, TtsJobRecord] = {}
        self._tasks: set[asyncio.Task[None]] = set()
        self._lock = asyncio.Lock()

    async def enqueue(
        self,
        text: str,
        voice_id: str,
        language: str,
        speed: float = 1.0,
    ) -> TtsJobRecord:
        await self.cleanup_expired_jobs()
        job_id = str(uuid.uuid4())
        record = TtsJobRecord(
            job_id=job_id,
            voice_id=voice_id,
            language=language,
            speed=speed,
            status="queued",
        )
        async with self._lock:
            self._jobs[job_id] = record

        task = asyncio.create_task(self._run_job(record, text))
        self._tasks.add(task)
        task.add_done_callback(self._tasks.discard)
        logger.info("tts_job_queued job_id=%s voice_id=%s", job_id, voice_id)
        return record

    async def get(self, job_id: str) -> TtsJobRecord | None:
        async with self._lock:
            return self._jobs.get(job_id)

    async def _run_job(self, record: TtsJobRecord, text: str) -> None:
        output_path = safe_audio_path(self._storage_dir, record.job_id)
        async with self._semaphore:
            async with self._lock:
                record.status = "processing"
                record.updated_at = time.time()
            logger.info("tts_job_processing job_id=%s", record.job_id)

            try:
                saved_path = await self._provider.synthesize_to_file(
                    text=text,
                    voice_id=record.voice_id,
                    language=record.language,
                    output_path=output_path,
                    timeout_seconds=self._generation_timeout_seconds,
                    speed=record.speed,
                )
                async with self._lock:
                    record.audio_path = saved_path
                    record.status = "succeeded"
                    record.error = None
                    record.updated_at = time.time()
                logger.info("tts_job_succeeded job_id=%s", record.job_id)
            except asyncio.TimeoutError:
                self._safe_delete(output_path)
                async with self._lock:
                    record.status = "failed"
                    record.error = "Quá thời gian xử lý lồng tiếng AI. Vui lòng thử lại."
                    record.updated_at = time.time()
                logger.warning("tts_job_timeout job_id=%s", record.job_id)
            except (TtsSdkUnavailableError, TtsBackendError) as exc:
                self._safe_delete(output_path)
                async with self._lock:
                    record.status = "failed"
                    record.error = str(exc)
                    record.updated_at = time.time()
                logger.warning("tts_job_failed job_id=%s reason=provider_error", record.job_id)
            except Exception as exc:
                self._safe_delete(output_path)
                async with self._lock:
                    record.status = "failed"
                    record.error = sanitize_sdk_error(exc)
                    record.updated_at = time.time()
                logger.warning("tts_job_failed job_id=%s reason=unexpected_error", record.job_id)

    async def cleanup_expired_jobs(self) -> None:
        cutoff = time.time() - self._job_ttl_seconds
        expired_paths: list[Path] = []
        async with self._lock:
            expired_ids = [
                jid
                for jid, rec in self._jobs.items()
                if rec.updated_at < cutoff and rec.status in ("succeeded", "failed")
            ]
            for jid in expired_ids:
                rec = self._jobs.pop(jid)
                if rec.audio_path:
                    expired_paths.append(rec.audio_path)

        for path in expired_paths:
            self._safe_delete(path)

    async def shutdown(self) -> None:
        for task in list(self._tasks):
            task.cancel()
        if self._tasks:
            await asyncio.gather(*self._tasks, return_exceptions=True)

    @staticmethod
    def _safe_delete(path: Path) -> None:
        try:
            if path.exists():
                path.unlink()
        except OSError:
            pass
