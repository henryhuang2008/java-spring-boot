"""Create ignored local settings for the Stage 1 demo."""

from pathlib import Path
import secrets

import bcrypt


root = Path(__file__).resolve().parent.parent
env_file = root / ".env"
hash_file = root / ".user-secrets.properties"
if env_file.exists() or hash_file.exists():
    raise SystemExit("Local settings already exist; no files were changed.")

alice_password = secrets.token_urlsafe(18)
bob_password = secrets.token_urlsafe(18)
database_password = secrets.token_urlsafe(24)


def password_hash(password):
    return "{bcrypt}" + bcrypt.hashpw(password.encode(), bcrypt.gensalt()).decode()


env_file.write_text(
    "\n".join(
        [
            "API_PORT=8081",
            "DB_HOST=localhost",
            "DB_PORT=5434",
            "DB_USER=aop_app",
            "DB_PASSWORD=" + database_password,
            "TENANT_A_DB_NAME=aop_tenant_a",
            "TENANT_B_DB_NAME=aop_tenant_b",
            "REDIS_HOST=localhost",
            "REDIS_PORT=6380",
            "REDIS_TIMEOUT=2s",
            "REDIS_RETRY_ATTEMPTS=1",
            "DEMO_A_PASSWORD=" + alice_password,
            "DEMO_B_PASSWORD=" + bob_password,
            "LOCK_WAIT=2s",
            "LOCK_WATCHDOG=30s",
        ]
    )
    + "\n",
    encoding="utf-8",
)
hash_file.write_text(
    "DEMO_A_PASSWORD_HASH=" + password_hash(alice_password) + "\n"
    "DEMO_B_PASSWORD_HASH=" + password_hash(bob_password) + "\n",
    encoding="utf-8",
)
print("Created ignored .env and .user-secrets.properties files.")
