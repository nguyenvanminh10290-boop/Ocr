# HanSub AI Dubbing Backend (FastAPI + capcut-tts-api)

Backend Python FastAPI đóng vai trò lớp trung gian an toàn giữa app Android **HanSub** và SDK `K07VN/capcut-tts-api`.
Android chỉ giao tiếp với backend này qua HTTPS và **không** gọi trực tiếp endpoint nội bộ của CapCut hay nhúng secret trong APK.

## Yêu cầu
- Python 3.10+
- `git` (để cài `capcut-tts-api` trực tiếp từ GitHub)

## Cài đặt & chạy cục bộ

```bash
cd backend
python -m venv .venv
source .venv/bin/activate   # Windows: .venv\Scripts\activate
pip install --upgrade pip
pip install -r requirements.txt
cp .env.example .env
```

Chỉnh `AUDIO_SIGNING_SECRET` trong `backend/.env` thành chuỗi ngẫu nhiên dài (ví dụ `openssl rand -hex 32`), sau đó khởi chạy server:

```bash
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

> Lưu ý: Môi trường Android hiện đại yêu cầu HTTPS. Khi kết nối từ thiết bị thật hoặc APK release, hãy đặt backend sau reverse proxy HTTPS (Caddy, Nginx + Let's Encrypt, Cloudflare Tunnel, Railway, Fly.io, Render...) và cấu hình `PUBLIC_BASE_URL=https://your-domain.example.com` trong `backend/.env`.

## Cấu hình URL cho app Android (`BACKEND_BASE_URL`)

Mở file `gradle.properties` ở thư mục gốc dự án Android (hoặc truyền qua CLI / biến môi trường):

```properties
BACKEND_BASE_URL=https://tts.your-domain.example.com
```

Hoặc build bằng tham số Gradle:

```bash
./gradlew :app:assembleDebug -PBACKEND_BASE_URL=https://tts.your-domain.example.com
```

## Chạy kiểm thử backend

```bash
cd backend
pytest
```

## API Contract
- `GET /api/v1/voices?language=vi-VN` -> `{ "voices": [{ "id", "name", "language" }] }`
- `POST /api/v1/tts` (`202 Accepted`) -> `{ "job_id", "status": "queued" }`
- `GET /api/v1/tts/{job_id}` -> `{ "job_id", "status": "queued|processing|succeeded|failed", "audio_url", "error" }`
- `GET /api/v1/tts/{job_id}/audio?expires=...&sig=...` -> Stream MP3 có chữ ký HMAC & thời hạn.
