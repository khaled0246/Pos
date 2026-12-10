import copy
import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from prepare_google_services import (  # noqa: E402
    ConfigurationError, application_id, prepare, validate_config,
)

PACKAGE = "com.aistudio.smartpos.eg7k2m"


def fixture():
    # Synthetic configuration only; not usable Firebase credentials.
    return {
        "project_info": {"project_id": "unit-test", "project_number": "123456789"},
        "client": [{
            "client_info": {
                "mobilesdk_app_id": "1:123456789:android:test",
                "android_client_info": {"package_name": PACKAGE},
            },
            "api_key": [{"current_key": "test-only-key"}],
            "oauth_client": [{"client_type": 3, "client_id": "test.apps.googleusercontent.com"}],
        }],
    }


class GoogleServicesTests(unittest.TestCase):
    def test_application_id_matches_app(self):
        self.assertEqual(application_id(), PACKAGE)

    def test_valid_configuration(self):
        config = fixture()
        self.assertEqual(validate_config(json.dumps(config), PACKAGE), config)

    def test_selects_matching_android_client(self):
        config = fixture()
        other = copy.deepcopy(config["client"][0])
        other["client_info"]["android_client_info"]["package_name"] = "other.app"
        other["oauth_client"] = []
        config["client"].insert(0, other)
        validate_config(json.dumps(config), PACKAGE)

    def test_wrong_package_rejected(self):
        with self.assertRaisesRegex(ConfigurationError, "No Firebase Android client"):
            validate_config(json.dumps(fixture()), "other.app")

    def test_web_oauth_required(self):
        for oauth in ([], [{"client_type": 1, "client_id": "android.apps.googleusercontent.com"}],
                      [{"client_type": 3, "client_id": ""}], None):
            with self.subTest(oauth=oauth):
                config = fixture()
                config["client"][0]["oauth_client"] = oauth
                with self.assertRaisesRegex(ConfigurationError, "Web OAuth client"):
                    validate_config(json.dumps(config), PACKAGE)

    def test_missing_required_values(self):
        for section, key in (("project_info", "project_id"), ("project_info", "project_number"),
                             ("client_info", "mobilesdk_app_id")):
            with self.subTest(key=key):
                config = fixture()
                target = config[section] if section == "project_info" else config["client"][0][section]
                del target[key]
                with self.assertRaises(ConfigurationError):
                    validate_config(json.dumps(config), PACKAGE)
        config = fixture()
        config["client"][0]["api_key"] = []
        with self.assertRaisesRegex(ConfigurationError, "API key"):
            validate_config(json.dumps(config), PACKAGE)

    def test_malformed_input_does_not_leak_contents(self):
        for text in ("private-value-not-json", "null", "[]", '{}', '{"client": null}'):
            with self.subTest(text=text):
                with self.assertRaises(ConfigurationError) as result:
                    validate_config(text, PACKAGE)
                self.assertNotIn("private-value-not-json", str(result.exception))

    def test_missing_file_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(ConfigurationError, "configuration is missing"):
                prepare(Path(directory) / "google-services.json", "", PACKAGE)

    def test_secret_restored_and_overrides_local_file(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "google-services.json"
            path.write_text("old invalid file", encoding="utf-8")
            text = json.dumps(fixture())
            prepare(path, text, PACKAGE)
            self.assertEqual(path.read_text(encoding="utf-8"), text)

    def test_local_file_supported(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "google-services.json"
            text = json.dumps(fixture())
            path.write_text(text, encoding="utf-8")
            prepare(path, "", PACKAGE)
            self.assertEqual(path.read_text(encoding="utf-8"), text)

    def test_invalid_secret_does_not_overwrite_file(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "google-services.json"
            original = json.dumps(fixture())
            path.write_text(original, encoding="utf-8")
            with self.assertRaises(ConfigurationError):
                prepare(path, "invalid", PACKAGE)
            self.assertEqual(path.read_text(encoding="utf-8"), original)


if __name__ == "__main__":
    unittest.main()
