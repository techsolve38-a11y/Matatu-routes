"""Authenticated sync endpoints. DELETE /v1/me implements the right to erasure (Kenya DPA 2019, s.40)."""
from fastapi import APIRouter, Depends, HTTPException, Response, status
from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from ..auth import current_user
from ..db import get_db
from ..models import AudioProfile, Destination, Device, Journey, Subscription, User, UserPreferences
from ..schemas import DestinationIn, DestinationOut, JourneySummaryIn, JourneySummaryOut, PreferencesIn, PreferencesOut

router = APIRouter(prefix="/v1/me")


@router.get("/preferences", response_model=PreferencesOut)
def get_preferences(user: User = Depends(current_user), db: Session = Depends(get_db)) -> PreferencesOut:
    prefs = db.get(UserPreferences, user.id)
    if prefs is None:
        return PreferencesOut()
    return PreferencesOut(
        units=prefs.units,
        voice_language=prefs.voice_language,
        thresholds=prefs.alert_config.get("thresholds", []),
        updated_at=prefs.updated_at,
    )


@router.put("/preferences", response_model=PreferencesOut)
def put_preferences(body: PreferencesIn, user: User = Depends(current_user), db: Session = Depends(get_db)) -> PreferencesOut:
    if len({t.level for t in body.thresholds}) != len(body.thresholds):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Duplicate alert level")
    prefs = db.get(UserPreferences, user.id) or UserPreferences(user_id=user.id)
    prefs.units = body.units
    prefs.voice_language = body.voice_language
    prefs.alert_config = {"thresholds": [t.model_dump() for t in body.thresholds]}
    db.add(prefs)
    db.commit()
    return get_preferences(user, db)


@router.get("/destinations", response_model=list[DestinationOut])
def list_destinations(user: User = Depends(current_user), db: Session = Depends(get_db)):
    return db.scalars(select(Destination).where(Destination.user_id == user.id).order_by(Destination.name)).all()


@router.post("/destinations", response_model=DestinationOut, status_code=status.HTTP_201_CREATED)
def add_destination(body: DestinationIn, user: User = Depends(current_user), db: Session = Depends(get_db)):
    d = Destination(user_id=user.id, **body.model_dump())
    db.add(d)
    db.commit()
    return d


@router.delete("/destinations/{destination_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_destination(destination_id: int, user: User = Depends(current_user), db: Session = Depends(get_db)):
    d = db.get(Destination, destination_id)
    if d is None or d.user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Not found")
    db.delete(d)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.put("/journeys", response_model=JourneySummaryOut)
def upsert_journey(body: JourneySummaryIn, user: User = Depends(current_user), db: Session = Depends(get_db)):
    """Idempotent by client_id so retries from flaky mobile networks never duplicate history."""
    j = db.scalar(select(Journey).where(Journey.user_id == user.id, Journey.client_id == body.client_id))
    if j is None:
        j = Journey(user_id=user.id, client_id=body.client_id)
    for k, v in body.model_dump().items():
        setattr(j, k, v)
    db.add(j)
    db.commit()
    return j


@router.get("/journeys", response_model=list[JourneySummaryOut])
def list_journeys(user: User = Depends(current_user), db: Session = Depends(get_db)):
    return db.scalars(select(Journey).where(Journey.user_id == user.id).order_by(Journey.id.desc()).limit(200)).all()


@router.delete("", status_code=status.HTTP_204_NO_CONTENT)
def delete_account(user: User = Depends(current_user), db: Session = Depends(get_db)):
    for model in (Journey, Destination, UserPreferences, AudioProfile, Device, Subscription):
        db.execute(delete(model).where(model.user_id == user.id))
    db.delete(user)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
