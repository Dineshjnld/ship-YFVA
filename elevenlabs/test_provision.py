import os
import unittest
from unittest.mock import patch

import provision


class ProvisioningTests(unittest.TestCase):
    def test_session_identity_is_platform_bound(self):
        configs = provision.tool_configs("https://test.example/", "secret-id")
        self.assertEqual(len(configs), 6)
        for cfg in configs:
            schema = cfg["api_schema"]
            self.assertEqual(schema["url"], "https://test.example/tools/" + cfg["name"])
            self.assertEqual(schema["request_headers"], {"X-OmniDot-Key": {"secret_id": "secret-id"}})
            body = schema["request_body_schema"]
            self.assertEqual(body["properties"]["conversation_id"]["dynamic_variable"], "system__conversation_id")
            self.assertIn("conversation_id", body["required"])
            self.assertNotIn("device_id", body["properties"])

    def test_rejects_unencrypted_or_credential_bearing_urls(self):
        for url in ["http://test.example", "https://key@test.example", "https://test.example?q=secret"]:
            with self.subTest(url=url), self.assertRaises(ValueError):
                provision.tool_configs(url, "secret-id")

    def test_prior_tools_are_reused(self):
        url = "https://test.example"
        configs = provision.tool_configs(url, "secret-id")
        ids = [f"tool-{i}" for i in range(len(configs))]
        def fixture(method, path, data=None):
            self.assertEqual(method, "GET")
            if path.startswith("/agents/"):
                return {"conversation_config": {"agent": {"prompt": {"tool_ids": ids}}}}
            return {"tools": [{"id": i, "tool_config": c} for i, c in zip(ids, configs)]}
        with patch.object(provision, "api", side_effect=fixture), patch("builtins.print"):
            provision.deploy(url, "secret-id")

    def test_existing_secret_is_reused(self):
        from hashlib import sha256
        value = "local-test-value" * 3
        name = "omnidot-webhook-" + sha256(value.encode()).hexdigest()[:16]
        result = {"secrets": [{"name": name, "secret_id": "secret-id"}]}
        with patch.dict(os.environ, {"OMNIDOT_WEBHOOK_KEY": value}), patch.object(provision, "api", return_value=result) as api:
            self.assertEqual(provision.workspace_secret(), "secret-id")
            self.assertEqual(api.call_count, 1)
            self.assertEqual(api.call_args.args[0], "GET")


if __name__ == "__main__":
    unittest.main()
