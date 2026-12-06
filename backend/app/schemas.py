"""API contracts. Journey uploads carry a summary only; there is deliberately no coordinate-track field."""
from datetime import datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

AlertLevel = Literal["EARLY", "PREPARE", "FINAL"]
JourneyStatus = Literal["COMPLETED", "CANCELLED", "ARRIVED"]


class Threshold(BaseModel):
    level: AlertLevel
    distance_meters: int = Field(ge=100, le=20_000)
    eta_seconds: int | None = Field(default=None, ge=30, le=3_600)
    enabled: bool = True


class PreferencesIn(BaseModel):
    units: Literal["METRIC", "IMPERIAL"] = "METRIC"
    voice_language: Literal["en", "sw"] = "en"
    thresholds: list[Threshold] = Field(default_factory=list, max_length=3)


class PreferencesOut(PreferencesIn):
    updated_at: datetime | None = None


class DestinationIn(BaseModel):
    name: str = Field(min_length=1, max_length=200)
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)
    place_id: str | None = Field(default=None, max_length=256)


class DestinationOut(DestinationIn):
    model_config = ConfigDict(from_attributes=True)
    id: int


class JourneySummaryIn(BaseModel):
    model_config = ConfigDict(extra="forbid")  # reject anything that looks like a GPS track
    client_id: str = Field(min_length=1, max_length=64)
    destination_name: str = Field(min_length=1, max_length=200)
    status: JourneyStatus
    started_at: datetime | None = None
    ended_at: datetime | None = None
    alert_levels: list[AlertLevel] = Field(default_factory=list, max_length=3)


class JourneySummaryOut(JourneySummaryIn):
    model_config = ConfigDict(from_attributes=True, extra="ignore")
    id: int


class FeedbackIn(BaseModel):
    message: str = Field(min_length=1, max_length=2000)
    category: Literal["general", "bug", "alert_missed", "alert_early", "feature"] = "general"
    app_version: str | None = Field(default=None, max_length=32)


class RemoteConfig(BaseModel):
    min_supported_version_code: int
    default_country: str
    recommended_thresholds: list[Threshold]
