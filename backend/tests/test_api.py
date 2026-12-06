import pytest
from fastapi.testclient import TestClient
from sqlalchemy.pool import StaticPool

from app import db as db_module
from app.auth import AuthenticatedUid, verify_token
from app.main import create_app


@pytest.fixture()
def client():
    app = create_app("sqlite://", create_schema=False)
    # In-memory SQLite shared across threads for the TestClient.
    from sqlalchemy import create_engine
    from sqlalchemy.orm import sessionmaker

    engine = create_engine("sqlite://", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    db_module.Base.metadata.create_all(engine)
    db_module._SessionLocal = sessionmaker(bind=engine, autoflush=False, expire_on_commit=False)
    uid = {"value": "user-a"}
    app.dependency_overrides[verify_token] = lambda: AuthenticatedUid(uid["value"])
    with TestClient(app) as c:
        c.uid = uid
        yield c


def test_health_and_config(client):
    assert client.get("/health").json() == {"status": "ok"}
    cfg = client.get("/v1/config").json()
    assert cfg["default_country"] == "KE"
    assert [t["distance_meters"] for t in cfg["recommended_thresholds"]] == [2000, 1000, 300]


def test_feedback_is_validated(client):
    assert client.post("/v1/feedback", json={"message": "Alarm was great"}).status_code == 201
    assert client.post("/v1/feedback", json={"message": ""}).status_code == 422
    assert client.post("/v1/feedback", json={"message": "x", "category": "spam"}).status_code == 422


def test_sync_requires_token_when_not_overridden():
    app = create_app("sqlite://", create_schema=True)
    with TestClient(app) as c:
        assert c.get("/v1/me/preferences").status_code == 401


def test_preferences_round_trip_and_validation(client):
    body = {"units": "METRIC", "voice_language": "sw", "thresholds": [{"level": "FINAL", "distance_meters": 300, "eta_seconds": 90}]}
    r = client.put("/v1/me/preferences", json=body)
    assert r.status_code == 200
    assert r.json()["voice_language"] == "sw"
    assert client.get("/v1/me/preferences").json()["thresholds"][0]["level"] == "FINAL"
    bad = {"thresholds": [{"level": "FINAL", "distance_meters": 10}]}
    assert client.put("/v1/me/preferences", json=bad).status_code == 422
    dup = {"thresholds": [{"level": "FINAL", "distance_meters": 300}, {"level": "FINAL", "distance_meters": 400}]}
    assert client.put("/v1/me/preferences", json=dup).status_code == 422


def test_journey_upload_rejects_gps_tracks_and_is_idempotent(client):
    summary = {"client_id": "j-1", "destination_name": "Westlands", "status": "COMPLETED", "alert_levels": ["EARLY", "FINAL"]}
    assert client.put("/v1/me/journeys", json=summary).status_code == 200
    assert client.put("/v1/me/journeys", json={**summary, "status": "CANCELLED"}).status_code == 200
    journeys = client.get("/v1/me/journeys").json()
    assert len(journeys) == 1 and journeys[0]["status"] == "CANCELLED"
    with_track = {**summary, "client_id": "j-2", "points": [[-1.28, 36.82]]}
    assert client.put("/v1/me/journeys", json=with_track).status_code == 422


def test_users_are_isolated_and_account_deletion_erases_data(client):
    r = client.post("/v1/me/destinations", json={"name": "Home", "latitude": -1.3, "longitude": 36.8})
    dest_id = r.json()["id"]
    client.put("/v1/me/journeys", json={"client_id": "j", "destination_name": "Home", "status": "COMPLETED"})

    client.uid["value"] = "user-b"
    assert client.get("/v1/me/destinations").json() == []
    assert client.delete(f"/v1/me/destinations/{dest_id}").status_code == 404

    client.uid["value"] = "user-a"
    assert client.delete("/v1/me").status_code == 204
    assert client.get("/v1/me/destinations").json() == []
    assert client.get("/v1/me/journeys").json() == []
