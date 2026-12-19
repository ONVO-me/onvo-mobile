"""Unit tests for the ONVO E2E demo harness, launch flags, selectors, and two-phase scenarios."""
import json
import os
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest import mock

from e2e import android, x86sim
from e2e.check_result import Evidence, write_junit
from e2e.scenarios import exercise
from e2e.selectors import check_rtl_tab_order, find_label_key, has_arabic_text

FAKE_PNG = b"\x89PNG\r\n\x1a\n" + b"\x00" * 32


class FakeClient:
    """In-memory ui-test-actions Client simulating Auth -> DemoMode 5 tabs -> Thread -> Arabic RTL."""

    def __init__(self):
        self.screen = "auth"
        self.lang = "en"
        self.demo_active = False

    def command(self, name: str, params: dict, request_id: str | None = None):
        if name == "tree.snapshot":
            return {"ok": True, "result": {"snapshot_id": "s1", "viewport": {"width": 402, "height": 874}, "nodes": self._nodes()}}
        if name == "element.click":
            nid = params["id"]
            if nid == "tab_timeline":
                self.screen = "timeline"
            elif nid == "tab_discover":
                self.screen = "discover"
            elif nid == "tab_inbox":
                self.screen = "inbox"
            elif nid == "tab_notifications":
                self.screen = "notifications"
            elif nid == "tab_profile":
                self.screen = "profile"
            elif nid == "post_101":
                self.screen = "thread"
            elif nid == "btn_back":
                self.screen = "timeline" if self.screen == "thread" else "profile"
            elif nid == "btn_done":
                self.screen = "timeline"
            elif nid == "btn_settings":
                self.screen = "settings"
            elif nid == "btn_appearance":
                self.screen = "appearance"
            elif nid == "btn_arabic":
                self.lang = "ar"
            return {"ok": True, "result": {}}
        if name in ("screenshot.capture", "app.terminate"):
            return {"ok": True, "result": {}}
        return {"ok": True, "result": {}}

    def fetch(self, path: str, **_kwargs) -> bytes:
        assert path == "/v2/screenshot/latest"
        return FAKE_PNG

    def _tabs(self) -> list[dict]:
        if self.lang == "ar":
            # RTL: Timeline rightmost (x=330), Profile leftmost (x=10)
            specs = [
                ("tab_timeline", "الموجز", 330),
                ("tab_discover", "بحث", 250),
                ("tab_inbox", "الوارد", 170),
                ("tab_notifications", "الإشعارات", 90),
                ("tab_profile", "الملف الشخصي", 10),
            ]
        else:
            specs = [
                ("tab_timeline", "Timeline", 10),
                ("tab_discover", "Discover", 90),
                ("tab_inbox", "Inbox", 170),
                ("tab_notifications", "Notifications", 250),
                ("tab_profile", "Profile", 330),
            ]
        return [
            {"id": nid, "label": lbl, "role": "tab", "bounds": {"x": x, "y": 800, "width": 60, "height": 48}}
            for nid, lbl, x in specs
        ]

    def _nodes(self) -> list[dict]:
        if self.screen == "auth":
            return [
                {"id": "logo", "label": "onvo", "role": "image", "bounds": {"x": 150, "y": 120, "width": 100, "height": 54}},
                {"id": "login", "label": "Sign in", "role": "button", "bounds": {"x": 40, "y": 420, "width": 320, "height": 48}},
            ]
        if self.screen == "timeline":
            return [
                {
                    "id": "btn_appearance",
                    "label": "Theme" if self.lang == "en" else "السمة",
                    "role": "button",
                    "bounds": {"x": 352, "y": 54, "width": 34, "height": 34},
                },
                {
                    "id": "post_101",
                    "label": "the new liquid glass timeline is unreal — everything just floats",
                    "role": "button",
                    "bounds": {"x": 16, "y": 220, "width": 370, "height": 120},
                },
                *self._tabs(),
            ]
        if self.screen == "discover":
            return [
                {"id": "u1", "label": "Imani Cole", "role": "static_text", "bounds": {"x": 16, "y": 200, "width": 300, "height": 48}},
                *self._tabs(),
            ]
        if self.screen == "inbox":
            return [
                {"id": "q1", "label": "Inbox", "role": "static_text", "bounds": {"x": 16, "y": 120, "width": 200, "height": 40}},
                *self._tabs(),
            ]
        if self.screen == "notifications":
            return [
                {"id": "n1", "label": "Noah liked your post", "role": "static_text", "bounds": {"x": 16, "y": 200, "width": 300, "height": 48}},
                *self._tabs(),
            ]
        if self.screen == "profile":
            return [
                {"id": "p1", "label": "Maya Adeyemi", "role": "static_text", "bounds": {"x": 16, "y": 140, "width": 200, "height": 40}},
                {"id": "btn_settings", "label": "Settings" if self.lang == "en" else "الإعدادات", "role": "button", "bounds": {"x": 340, "y": 60, "width": 44, "height": 44}},
                *self._tabs(),
            ]
        if self.screen == "thread":
            return [
                {"id": "btn_back", "label": "Back", "role": "button", "bounds": {"x": 16, "y": 60, "width": 44, "height": 44}},
                {"id": "body", "label": "the new liquid glass timeline is unreal", "role": "static_text", "bounds": {"x": 16, "y": 180, "width": 370, "height": 120}},
            ]
        if self.screen == "settings":
            return [
                {"id": "btn_back", "label": "Back" if self.lang == "en" else "رجوع", "role": "button", "bounds": {"x": 16, "y": 60, "width": 44, "height": 44}},
                {"id": "btn_appearance", "label": "Appearance & language", "role": "button", "bounds": {"x": 16, "y": 220, "width": 370, "height": 52}},
            ]
        if self.screen == "appearance":
            return [
                {"id": "btn_done", "label": "Done" if self.lang == "en" else "تم", "role": "button", "bounds": {"x": 330, "y": 420, "width": 56, "height": 40}},
                {"id": "btn_arabic", "label": "العربية", "role": "button", "bounds": {"x": 16, "y": 560, "width": 370, "height": 52}},
            ]
        return []


class E2EHarnessTests(unittest.TestCase):
    def test_android_launch_cmd_normal_and_demo(self):
        normal = android.build_launch_cmd("me.onvo.onvo.kmp.dev", device="emulator-5554")
        self.assertEqual(
            normal,
            ["adb", "-s", "emulator-5554", "shell", "am", "start", "-W", "-n", "me.onvo.onvo.kmp.dev/me.onvo.composeApp.MainActivity"],
        )
        demo = android.build_launch_cmd("me.onvo.onvo.kmp.dev", device="emulator-5554", demo=True, demo_screen="timeline")
        self.assertIn("--ez", demo)
        self.assertIn("onvo_demo", demo)
        self.assertIn("true", demo)
        self.assertIn("onvo_demo_screen", demo)
        self.assertIn("timeline", demo)

    def test_x86sim_launch_cmd_normal_and_demo(self):
        normal = x86sim.build_launch_cmd("me.onvo.ONVO", device="onvo-sim")
        self.assertEqual(normal, ["x86sim", "--phone", "onvo-sim", "launch", "me.onvo.ONVO"])
        demo = x86sim.build_launch_cmd("me.onvo.ONVO", device="onvo-sim", demo=True, demo_screen="timeline")
        self.assertEqual(
            demo,
            [
                "x86sim", "--phone", "onvo-sim", "launch",
                "--env", "ONVO_DEMO=1",
                "--env", "ONVO_DEMO_SCREEN=timeline",
                "me.onvo.ONVO", "--", "--demo",
            ],
        )

    def test_rtl_tab_order_detection(self):
        ltr = [
            {"id": "1", "label": "Timeline", "bounds": {"x": 10, "y": 800, "width": 60, "height": 40}},
            {"id": "2", "label": "Profile", "bounds": {"x": 330, "y": 800, "width": 60, "height": 40}},
        ]
        rtl = [
            {"id": "1", "label": "الموجز", "bounds": {"x": 330, "y": 800, "width": 60, "height": 40}},
            {"id": "2", "label": "الملف الشخصي", "bounds": {"x": 10, "y": 800, "width": 60, "height": 40}},
        ]
        self.assertFalse(has_arabic_text(ltr))
        self.assertFalse(check_rtl_tab_order(ltr, 874))
        self.assertTrue(has_arabic_text(rtl))
        self.assertTrue(check_rtl_tab_order(rtl, 874))
        self.assertEqual(find_label_key(rtl, "tab_timeline", "ar", prefer_bottom=True)["id"], "1")

    def test_two_phase_demo_exercise_end_to_end(self):
        client = FakeClient()
        evidence = Evidence("ios")
        diag: list[str] = []

        def fake_relaunch(ui, *, screen="timeline"):
            client.demo_active = True
            client.screen = screen
            return True

        with tempfile.TemporaryDirectory() as tmp:
            shots = Path(tmp) / "screenshots"
            shots.mkdir()
            with mock.patch.dict(os.environ, {"ONVO_ROW": "ios", "ONVO_E2E_DEMO": "1"}, clear=False):
                exercise(client, evidence, shots, diag, relaunch_fn=fake_relaunch)

            for case_id, (status, _, _) in evidence.results.items():
                self.assertEqual(status, "pass", f"Expected {case_id} to pass, got {status} (diag={diag})")
            self.assertTrue(evidence.rtl_verified)
            expected_shots = {
                "01-auth",
                "02-tab-timeline",
                "03-tab-discover",
                "04-tab-inbox",
                "05-tab-notifications",
                "06-tab-profile",
                "07-thread-detail",
                "08-arabic-rtl",
            }
            self.assertEqual(evidence.screens, expected_shots)

            junit_path = Path(tmp) / "junit.xml"
            write_junit(junit_path, evidence.results, "ios")
            root = ET.parse(junit_path).getroot()
            self.assertEqual(root.attrib["failures"], "0")
            self.assertEqual(root.attrib["skipped"], "0")
            manifest = evidence.manifest("abc123")
            self.assertEqual(len(json.loads(json.dumps(manifest))["screenshots"]), 8)


if __name__ == "__main__":
    unittest.main()
