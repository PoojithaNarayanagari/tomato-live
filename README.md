# Tomato Live

Order dispatch and live tracking backend (Java 17, Spring Boot 3, Redis 6.2+).

## Run

    export REDIS_URL=redis://localhost:6379
    export EVAL_ENABLED=true
    ./mvnw spring-boot:run

API docs: `/docs`. End-to-end check on Windows: `powershell -File test.ps1`.
Race tests (no Redis needed): `./mvnw test -Dtest=DispatchRaceTest`.
Load test with 100 riders and 200 orders: `python scripts/simulate.py --base http://localhost:8089`.

## Environment variables

| Name | Purpose |
|---|---|
| REDIS_URL | Redis connection |
| JWT_SECRET | Signing key, at least 32 characters |
| WEBHOOK_SECRET | Payment webhook secret |
| EVAL_ENABLED | Enables `/api/eval/actors` |
| ADMIN_EMAIL, ADMIN_PASSWORD | Admin login; admin is disabled if unset |
| DEV_TOKEN_ENABLED | Enables `/api/auth/token` (local use only) |

## API

| Endpoint | Who |
|---|---|
| POST /api/auth/register, /api/auth/login | anyone |
| POST /api/orders (Idempotency-Key) | customer |
| POST /api/orders/{id}/status | restaurant, rider, customer (cancel), admin |
| GET /api/orders/{id} and /track (SSE) | people linked to the order, admin |
| POST /api/riders/{id}/location | that rider |
| GET /api/riders/{id}/offers, POST .../{offerId}/accept | that rider |
| POST /api/payments/webhook | signed provider |
| POST /api/support/ask | logged in user |
| GET /api/admin/delays | admin |

SSE events: `status`, `rider_location` (with `etaSeconds`). Send the Bearer token in the header,
or as `?token=` for browser EventSource clients. Login and support are limited to 30 requests per minute per client.

## Known limitations

- Orders, offers and riders are held in memory, so a restart clears them. Run one instance only.
- Support answers are rule based from order data; no LLM tool calls yet.
- Accounts are in memory too, so users register again after a restart.
