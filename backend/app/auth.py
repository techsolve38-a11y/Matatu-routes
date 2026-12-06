"""Firebase ID-token verification. Accounts are optional in the app; only sync endpoints need one."""
import logging
from dataclasses import dataclass

from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy import select
from sqlalchemy.orm import Session

from .config import get_settings
from .db import get_db
from .models import User

log = logging.getLogger(__name__)
_bearer = HTTPBearer(auto_error=False)
_firebase_app = None


@dataclass(frozen=True)
class AuthenticatedUid:
    uid: str


def _verify_firebase_token(token: str) -> str:
    global _firebase_app
    settings = get_settings()
    if not settings.firebase_project_id:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Authentication is not configured")
    import firebase_admin
    from firebase_admin import auth as fb_auth

    if _firebase_app is None:
        # Uses Application Default Credentials (GOOGLE_APPLICATION_CREDENTIALS); no key in source.
        _firebase_app = firebase_admin.initialize_app(options={"projectId": settings.firebase_project_id})
    try:
        return fb_auth.verify_id_token(token, app=_firebase_app)["uid"]
    except Exception as e:  # firebase raises several unrelated types; all mean "not authenticated"
        log.info("Rejected ID token: %s", type(e).__name__)
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Invalid or expired token") from e


def verify_token(creds: HTTPAuthorizationCredentials | None = Depends(_bearer)) -> AuthenticatedUid:
    if creds is None or creds.scheme.lower() != "bearer":
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Missing bearer token")
    return AuthenticatedUid(_verify_firebase_token(creds.credentials))


def current_user(uid: AuthenticatedUid = Depends(verify_token), db: Session = Depends(get_db)) -> User:
    user = db.scalar(select(User).where(User.firebase_uid == uid.uid))
    if user is None:
        user = User(firebase_uid=uid.uid)
        db.add(user)
        db.commit()
    return user
