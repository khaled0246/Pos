#!/usr/bin/env python3
"""Restore and validate Firebase Android configuration without logging its contents."""

import json
import os
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
SETUP_HELP = (
    "See docs/firebase-setup.ar.md. Add the original Firebase Android configuration "
    "as the GOOGLE_SERVICES_JSON repository Actions secret."
)


class ConfigurationError(ValueError):
    pass


def require_string(value, label):
    if not isinstance(value, str) or not value.strip():
        raise ConfigurationError(f"Missing or invalid {label}. Download a new google-services.json from Firebase.")
    return value


def application_id():
    gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
    match = re.search(r'\bapplicationId\s*=\s*"([^"\n]+)"', gradle)
    if not match:
        raise ConfigurationError("Cannot determine applicationId from app/build.gradle.kts.")
    return match.group(1)


def validate_config(text, package_name):
    try:
        config = json.loads(text)
    except (ValueError, TypeError):
        raise ConfigurationError("google-services.json must contain the original valid JSON, not Base64 or a file path.") from None
    if not isinstance(config, dict):
        raise ConfigurationError("google-services.json must be a JSON object.")

    project = config.get("project_info")
    if not isinstance(project, dict):
        raise ConfigurationError("Missing project_info in google-services.json.")
    require_string(project.get("project_id"), "Firebase project_id")
    require_string(project.get("project_number"), "Firebase project_number")

    clients = config.get("client")
    if not isinstance(clients, list):
        raise ConfigurationError("Missing Android client list in google-services.json.")
    for client in clients:
        if not isinstance(client, dict):
            continue
        info = client.get("client_info")
        if not isinstance(info, dict):
            continue
        android = info.get("android_client_info")
        if not isinstance(android, dict) or android.get("package_name") != package_name:
            continue
        require_string(info.get("mobilesdk_app_id"), "Firebase mobilesdk_app_id")
        keys = client.get("api_key", [])
        if not isinstance(keys, list) or not any(
            isinstance(key, dict) and isinstance(key.get("current_key"), str)
            and key["current_key"].strip() for key in keys
        ):
            raise ConfigurationError("Missing Firebase API key for the Android client.")
        oauth = client.get("oauth_client", [])
        if not isinstance(oauth, list) or not any(
            isinstance(item, dict) and item.get("client_type") == 3
            and isinstance(item.get("client_id"), str)
            and item["client_id"].endswith(".apps.googleusercontent.com")
            for item in oauth
        ):
            raise ConfigurationError(
                "Missing Web OAuth client (client_type 3) for Google Sign-In. "
                "Enable Google in Firebase Authentication, then download google-services.json again."
            )
        return config
    raise ConfigurationError(f"No Firebase Android client matches applicationId {package_name}.")


def prepare(destination, secret, package_name):
    # A configured secret takes precedence over an older local file.
    if secret.strip():
        text = secret
    elif destination.is_file():
        text = destination.read_text(encoding="utf-8")
    else:
        raise ConfigurationError("Firebase configuration is missing: app/google-services.json was not supplied.")
    validate_config(text, package_name)
    # Only write after successful validation. Never print configuration values.
    if secret.strip():
        destination.write_text(text, encoding="utf-8")


def main():
    try:
        prepare(ROOT / "app/google-services.json", os.environ.get("GOOGLE_SERVICES_JSON", ""), application_id())
    except (ConfigurationError, OSError) as error:
        print(f"Firebase configuration error: {error}\n{SETUP_HELP}", file=sys.stderr)
        return 1
    print("Firebase Android configuration and Google Sign-In Web client validated.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
