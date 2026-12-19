"""Launch ONVO on the active E2E target (invoked by ui-test-actions `launch:`).

Respects ONVO_DEMO=1 and optional ONVO_DEMO_SCREEN when launching directly into demo mode.
"""
import os

from e2e.config import app_id, row


def main() -> None:
    target = row()
    bundle = app_id()
    demo = os.environ.get("ONVO_DEMO") == "1"
    demo_screen = os.environ.get("ONVO_DEMO_SCREEN") or None
    if target == "ios":
        from e2e import x86sim
        x86sim.launch(bundle, demo=demo, demo_screen=demo_screen)
    elif target == "android":
        from e2e import android
        android.launch(bundle, demo=demo, demo_screen=demo_screen)
    else:
        raise SystemExit(f"Unsupported ONVO_ROW: {target}")


if __name__ == "__main__":
    main()
