"""Readiness probe for ui-test-actions (`ready:` hook)."""
from e2e.config import app_id, row


def ready() -> bool:
    target = row()
    bundle = app_id()
    if target == "ios":
        from e2e import x86sim
        return x86sim.foreground(bundle)
    if target == "android":
        from e2e import android
        return android.foreground(bundle)
    return False


if __name__ == "__main__":
    raise SystemExit(0 if ready() else 1)
