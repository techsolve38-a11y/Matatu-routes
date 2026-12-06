# Destination Alert API (optional)

The Android app is fully functional **without** this backend: destination search, routing, journey
monitoring and every alert run on the device. The backend only adds opt-in sync, anonymous feedback
and remote configuration.

## Privacy by design
- No endpoint accepts GPS tracks. `PUT /v1/me/journeys` takes a summary only and rejects unknown fields (422).
- Feedback is anonymous: no user id or IP is stored.
- `DELETE /v1/me` erases every row tied to the account (Kenya Data Protection Act 2019, right to erasure).
- Accounts use Firebase ID tokens verified with Application Default Credentials. Without
  `DA_FIREBASE_PROJECT_ID`, sync endpoints return 503 and nothing is stored.

## Endpoints
| Method | Path | Auth |
|---|---|---|
| GET | `/health` | none |
| GET | `/v1/config` | none |
| POST | `/v1/feedback` | none |
| GET, PUT | `/v1/me/preferences` | Firebase |
| GET, POST | `/v1/me/destinations`; DELETE `/v1/me/destinations/{id}` | Firebase |
| GET, PUT | `/v1/me/journeys` (idempotent on `client_id`) | Firebase |
| DELETE | `/v1/me` | Firebase |

## Run locally
```bash
cp .env.example .env   # then set POSTGRES_PASSWORD
docker compose up --build
curl localhost:8000/health
```

## Tests
```bash
pip install -r requirements-dev.txt
pytest
```

## Not done yet
- Alembic migrations (the schema is created at start-up when `DA_CREATE_SCHEMA=true`).
- Push notifications (FCM) and subscriptions/billing: the tables exist, but no endpoints do.
- The Android app does not call this API yet; sync is planned behind an opt-in setting.
