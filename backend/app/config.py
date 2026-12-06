"""Runtime configuration from environment variables (never hard-coded secrets)."""
from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="DA_", env_file=".env", extra="ignore")

    database_url: str = "postgresql+psycopg://destination_alert:destination_alert@localhost:5432/destination_alert"
    # Firebase project used to verify ID tokens. Empty = protected endpoints return 503.
    firebase_project_id: str = ""
    # Remote config served to clients.
    min_supported_version_code: int = 1
    default_country: str = "KE"
    # Creates tables at start-up. Convenient for local Docker; use migrations in production.
    create_schema: bool = False


@lru_cache
def get_settings() -> Settings:
    return Settings()
