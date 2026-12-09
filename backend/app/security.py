from __future__ import annotations

import asyncio
import hashlib
import hmac
import time
import uuid
from collections import defaultdict, deque
from pathlib import Path

from fastapi import HTTPException, Request, status


def validate_job_id(job_id: str) -> str:
    try:
        parsed = uuid.UUID(job_id)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="job_id không hợp lệ.",
        ) from exc
    return str(parsed)


def safe_audio_path(storage_dir: Path, job_id: str) -> Path:
    validated_id = validate_job_id(job_id)
    root = storage_dir.resolve()
    target = (root / f"{validated_id}.mp3").resolve()
    if not target.is_relative_to(root):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Đường dẫn tệp âm thanh không hợp lệ.",
        )
    return target


def sign_audio_token(job_id: str, expires_at: int, secret: str) -> str:
    payload = f"{job_id}:{expires_at}".encode("utf-8")
    return hmac.new(secret.encode("utf-8"), payload, hashlib.sha256).hexdigest()


def verify_audio_signature(job_id: str, expires_at: int, signature: str, secret: str) -> bool:
    if expires_at < int(time.time()):
        return False
    expected = sign_audio_token(job_id, expires_at, secret)
    return hmac.compare_digest(expected, signature)


class SlidingWindowRateLimiter:
    """Thread/coroutine-safe in-memory sliding window rate limiter by client IP."""

    def __init__(self, max_requests: int, window_seconds: int) -> None:
        self.max_requests = max(1, max_requests)
        self.window_seconds = max(1, window_seconds)
        self._buckets: dict[str, deque[float]] = defaultdict(deque)
        self._lock = asyncio.Lock()

    async def check(self, request: Request) -> None:
        forwarded_for = request.headers.get("x-forwarded-for", "")
        client_ip = forwarded_for.split(",")[0].strip() if forwarded_for else ""
        if not client_ip and request.client:
            client_ip = request.client.host
        key = client_ip or "unknown"

        now = time.monotonic()
        cutoff = now - self.window_seconds

        async with self._lock:
            bucket = self._buckets[key]
            while bucket and bucket[0] < cutoff:
                bucket.popleft()
            if len(bucket) >= self.max_requests:
                raise HTTPException(
                    status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                    detail="Bạn đang gửi quá nhiều yêu cầu. Vui lòng thử lại sau ít phút.",
                )
            bucket.append(now)
