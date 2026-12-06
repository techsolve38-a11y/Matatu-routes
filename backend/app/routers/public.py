from fastapi import APIRouter, Depends, status
from sqlalchemy import text
from sqlalchemy.orm import Session

from ..config import get_settings
from ..db import get_db
from ..models import Feedback
from ..schemas import FeedbackIn, RemoteConfig, Threshold

router = APIRouter()

RECOMMENDED = [
    Threshold(level="EARLY", distance_meters=2000, eta_seconds=480),
    Threshold(level="PREPARE", distance_meters=1000, eta_seconds=240),
    Threshold(level="FINAL", distance_meters=300, eta_seconds=90),
]


@router.get("/health")
def health(db: Session = Depends(get_db)) -> dict:
    db.execute(text("SELECT 1"))
    return {"status": "ok"}


@router.get("/v1/config", response_model=RemoteConfig)
def remote_config() -> RemoteConfig:
    s = get_settings()
    return RemoteConfig(
        min_supported_version_code=s.min_supported_version_code,
        default_country=s.default_country,
        recommended_thresholds=RECOMMENDED,
    )


@router.post("/v1/feedback", status_code=status.HTTP_201_CREATED)
def submit_feedback(body: FeedbackIn, db: Session = Depends(get_db)) -> dict:
    """Anonymous feedback: no user id, no IP stored."""
    fb = Feedback(message=body.message.strip(), category=body.category, app_version=body.app_version)
    db.add(fb)
    db.commit()
    return {"id": fb.id}
