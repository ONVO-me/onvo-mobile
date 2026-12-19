"""Launch ONVO on the active E2E target (invoked by ui-test-actions `launch:`)."""
from e2e.config import app_id, row


def main() -> None:
    target = row()
    bundle = app_id()
    if target == "ios":
        from e2e import x86sim
        x86sim.launch(bundle)
    elif target == "android":
        from e2e import android
        android.launch(bundle)
    else:
        raise SystemExit(f"Unsupported ONVO_ROW: {target}")


if __name__ == "__main__":
    main()
