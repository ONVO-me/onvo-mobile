"""Deterministic live QA seeding, reset, and teardown for ONVO E2E comparison runs.

Reads credentials strictly from environment variables (never hardcoded or logged):
  ONVO_E2E_IDENTIFIER / ONVO_E2E_PASSWORD
  ONVO_E2E_PEER_IDENTIFIER / ONVO_E2E_PEER_PASSWORD
  ONVO_API_BASE_URL (default: https://api.onvo.me/v3)

Usage:
  python3 -m e2e.seed_live seed
  python3 -m e2e.seed_live reset
  python3 -m e2e.seed_live teardown
"""
import io
import json
import os
import struct
import sys
import time
import urllib.error
import urllib.request
import uuid
import zlib

API_BASE = os.environ.get("ONVO_API_BASE_URL", "https://api.onvo.me/v3").rstrip("/")
BASELINE_TAG = "[ONVO-QA]"
TEMP_TAG = "[E2E-TEMP]"

PRIMARY_BIO = "ONVO QA baseline profile. Building and testing unified KMP + iOS parity."
PEER_BIO = "ONVO QA peer account for two-way live DMs, replies, and stories."
BASELINE_BLOCKED_WORDS = ["qa_blocked_term"]


def _make_solid_jpeg_or_png(r: int, g: int, b: int, width: int = 256, height: int = 256) -> tuple[bytes, str, str]:
    """Generate a valid JPEG (via Pillow if available) or PNG (pure stdlib) for CDN upload."""
    try:
        from PIL import Image, ImageDraw

        img = Image.new("RGB", (width, height), (r, g, b))
        draw = ImageDraw.Draw(img)
        draw.ellipse(
            [width // 6, height // 6, width * 5 // 6, height * 5 // 6],
            fill=(min(r + 45, 255), min(g + 35, 255), min(b + 55, 255)),
        )
        buf = io.BytesIO()
        img.save(buf, format="JPEG", quality=88)
        return buf.getvalue(), "image/jpeg", "qa-image.jpg"
    except Exception:
        # Pure-stdlib valid RGB PNG fallback
        def chunk(tag: bytes, data: bytes) -> bytes:
            return (
                struct.pack("!I", len(data))
                + tag
                + data
                + struct.pack("!I", zlib.crc32(tag + data) & 0xFFFFFFFF)
            )

        raw = bytearray()
        for _ in range(height):
            raw.append(0)
            raw.extend(bytes([r, g, b]) * width)
        ihdr = struct.pack("!IIBBBBB", width, height, 8, 2, 0, 0, 0)
        png = (
            b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(bytes(raw), 6))
            + chunk(b"IEND", b"")
        )
        return png, "image/png", "qa-image.png"


class OnvoClient:
    def __init__(self, access_token: str | None = None):
        self.access_token = access_token

    def request(self, method: str, path: str, body=None, *, timeout: int = 25) -> tuple[int, dict]:
        headers = {"User-Agent": "ONVO-iOS/3.2.0", "Accept": "application/json"}
        data = None
        if body is not None:
            headers["Content-Type"] = "application/json"
            data = json.dumps(body).encode("utf-8")
        if self.access_token:
            headers["Authorization"] = f"Bearer {self.access_token}"
        req = urllib.request.Request(f"{API_BASE}{path}", data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                raw = resp.read().decode("utf-8", errors="replace")
                try:
                    parsed = json.loads(raw) if raw.strip() else {}
                except ValueError:
                    parsed = {"raw": raw[:200]}
                return resp.status, parsed
        except urllib.error.HTTPError as e:
            raw = e.read().decode("utf-8", errors="replace")
            try:
                parsed = json.loads(raw) if raw.strip() else {"raw": raw[:200]}
            except ValueError:
                parsed = {"raw": raw[:200]}
            return e.code, parsed

    def login(self, identifier: str, password: str) -> dict:
        code, resp = self.request("POST", "/auth/login", {"identifier": identifier, "password": password})
        if code != 200:
            raise RuntimeError(f"Login failed for QA account (HTTP {code})")
        data = resp.get("data", resp)
        self.access_token = data["access_token"]
        return data

    def status(self) -> dict:
        code, resp = self.request("GET", "/auth/status")
        if code != 200:
            raise RuntimeError(f"GET /auth/status failed (HTTP {code})")
        return resp.get("data", resp)

    def upload_image(self, kind: str, r: int, g: int, b: int, width: int = 320, height: int = 320) -> dict:
        img_bytes, mime, filename = _make_solid_jpeg_or_png(r, g, b, width, height)
        code, resp = self.request(
            "POST",
            "/uploads/permit",
            {"kind": kind, "file": {"name": filename, "size": len(img_bytes), "mime": mime}},
        )
        if code not in (200, 201):
            raise RuntimeError(f"POST /uploads/permit ({kind}) failed: HTTP {code} {resp}")
        permit = resp.get("data", resp)
        upload_url = permit["upload_url"]
        upload_token = permit["upload_token"]
        upload_id = permit.get("upload_id")

        boundary = f"onvo-qa-{uuid.uuid4().hex}"
        body = (
            f"--{boundary}\r\n"
            f'Content-Disposition: form-data; name="file"; filename="{filename}"\r\n'
            f"Content-Type: {mime}\r\n\r\n"
        ).encode("utf-8") + img_bytes + f"\r\n--{boundary}--\r\n".encode("utf-8")

        req = urllib.request.Request(
            upload_url,
            data=body,
            headers={
                "Authorization": f"Bearer {upload_token}",
                "Content-Type": f"multipart/form-data; boundary={boundary}",
                "User-Agent": "ONVO-iOS/3.2.0",
            },
            method="POST",
        )
        with urllib.request.urlopen(req, timeout=45) as resp_cdn:
            cdn_status = resp_cdn.status
            cdn_raw = resp_cdn.read().decode("utf-8", errors="replace")

        if cdn_status == 202 and upload_id:
            for _ in range(20):
                time.sleep(1.5)
                sc, sr = self.request("GET", f"/uploads/status/{upload_id}")
                sd = sr.get("data", sr)
                if sc == 200 and sd.get("ready"):
                    return {"url": sd.get("url"), "file_id": sd.get("file_id") or upload_id}
            raise RuntimeError(f"Upload status timed out for {upload_id}")

        parsed = json.loads(cdn_raw) if cdn_raw.strip() else {}
        data = parsed.get("data", parsed)
        return {"url": data.get("url"), "file_id": data.get("file_id") or upload_id}


def _env_creds() -> tuple[str, str, str, str]:
    p_id = os.environ.get("ONVO_E2E_IDENTIFIER", "").strip()
    p_pw = os.environ.get("ONVO_E2E_PASSWORD", "").strip()
    peer_id = os.environ.get("ONVO_E2E_PEER_IDENTIFIER", "").strip()
    peer_pw = os.environ.get("ONVO_E2E_PEER_PASSWORD", "").strip()
    if not (p_id and p_pw and peer_id and peer_pw):
        raise SystemExit(
            "Missing required env vars: ONVO_E2E_IDENTIFIER, ONVO_E2E_PASSWORD, "
            "ONVO_E2E_PEER_IDENTIFIER, ONVO_E2E_PEER_PASSWORD"
        )
    return p_id, p_pw, peer_id, peer_pw


def _extract_items(resp: dict) -> list[dict]:
    data = resp.get("data", resp)
    if isinstance(data, list):
        return data
    if isinstance(data, dict):
        for k in ("items", "posts", "stories", "messages", "conversations", "notifications"):
            if isinstance(data.get(k), list):
                return data[k]
    return []


def _reset_preferences_and_profile(primary: OnvoClient, peer: OnvoClient) -> None:
    primary.request(
        "POST",
        "/settings/profile",
        {"display_name": "ONVO QA Primary", "bio": PRIMARY_BIO},
    )
    primary.request(
        "POST",
        "/settings/links",
        {
            "links": [
                {"type": "ig", "url": "https://instagram.com/onvo"},
                {"type": "gh", "url": "https://github.com/ONVO-me"},
                {"type": "tw", "url": "https://x.com/onvo"},
            ]
        },
    )
    primary.request("POST", "/settings/preferences", {"section": "theme", "value": "dark"})
    primary.request("POST", "/settings/preferences", {"section": "language", "value": "en"})
    primary.request("POST", "/settings/preferences", {"section": "privacy_status", "value": "public"})
    primary.request("POST", "/settings/safety/blocked-words", {"words": BASELINE_BLOCKED_WORDS})

    peer.request(
        "POST",
        "/settings/profile",
        {"display_name": "ONVO QA Peer", "bio": PEER_BIO},
    )


def _cleanup_temp_items(primary: OnvoClient, primary_uid: str) -> int:
    removed = 0
    ids_to_delete: list[int] = []
    code, resp = primary.request("GET", f"/users/{primary_uid}/posts?limit=50")
    if code == 200:
        for post in _extract_items(resp):
            body = str(post.get("body") or post.get("text") or post.get("answer") or "")
            msg_id = post.get("message_id") or post.get("id")
            if TEMP_TAG in body and msg_id is not None:
                try:
                    ids_to_delete.append(int(msg_id))
                except (TypeError, ValueError):
                    pass
    if ids_to_delete:
        # v3 hard-delete endpoint is DELETE /v3/messages with {"ids": [int, ...]}
        dc, _ = primary.request("DELETE", "/messages", {"ids": ids_to_delete})
        if dc in (200, 204):
            removed = len(ids_to_delete)
        else:
            for mid in ids_to_delete:
                c1, _ = primary.request("DELETE", "/messages", {"ids": [mid]})
                if c1 in (200, 204):
                    removed += 1
    return removed


def run_seed() -> None:
    p_id, p_pw, peer_id, peer_pw = _env_creds()
    primary = OnvoClient()
    peer = OnvoClient()
    primary.login(p_id, p_pw)
    peer.login(peer_id, peer_pw)

    p_status = primary.status()
    peer_status = peer.status()
    p_user = p_status["user"]
    peer_user = peer_status["user"]
    p_uid = str(p_user["id"])
    peer_uid = str(peer_user["id"])
    print(f"Authenticated primary uid={p_uid} and peer uid={peer_uid}")

    # 1. Profile avatars via real CDN permit upload if not yet set
    if not p_user.get("avatar_url"):
        up = primary.upload_image("avatar", 109, 61, 245, 256, 256)
        primary.request("POST", "/settings/profile", {"avatar_upload_id": up["file_id"], "avatar_url": up["url"]})
        print(f"Uploaded primary avatar via CDN permit (file_id={bool(up.get('file_id'))})")
    if not peer_user.get("avatar_url"):
        up = peer.upload_image("avatar", 34, 166, 153, 256, 256)
        peer.request("POST", "/settings/profile", {"avatar_upload_id": up["file_id"], "avatar_url": up["url"]})
        print(f"Uploaded peer avatar via CDN permit (file_id={bool(up.get('file_id'))})")

    _reset_preferences_and_profile(primary, peer)

    # 2. Mutual follow so DMs, stories, and home feed all populate
    primary.request("POST", "/follows", {"target": int(peer_uid)})
    peer.request("POST", "/follows", {"target": int(p_uid)})
    print("Ensured mutual follow between primary and peer")

    # 3. Clean stale [E2E-TEMP] posts first so thread counts stay deterministic across runners,
    #    then ensure baseline posts (text + real CDN permit media + OG link card) exist.
    cleaned = _cleanup_temp_items(primary, p_uid)
    if cleaned:
        print(f"Cleaned {cleaned} stale {TEMP_TAG} posts before seeding")

    code, existing_resp = primary.request("GET", f"/users/{p_uid}/posts?limit=30")
    existing_posts = _extract_items(existing_resp) if code == 200 else []
    existing_bodies = " ".join(str(p.get("body") or p.get("text") or "") for p in existing_posts)

    primary_post_id = None
    for p in existing_posts:
        body = str(p.get("body") or p.get("text") or "")
        if f"{BASELINE_TAG} text-post" in body:
            primary_post_id = str(p.get("post_id") or p.get("id"))
            break
    if not primary_post_id and existing_posts:
        primary_post_id = str(existing_posts[0].get("post_id") or existing_posts[0].get("id"))

    if f"{BASELINE_TAG} text-post" not in existing_bodies:
        c, r = primary.request(
            "POST",
            "/posts",
            {
                "body": f"{BASELINE_TAG} text-post Testing live KMP + iOS Liquid Glass timeline parity across dark, light, and Arabic RTL.",
                "category": "tech",
                "visibility": "public",
            },
        )
        print(f"Created primary text post status={c}")
        if c in (200, 201):
            d = r.get("data", r)
            primary_post_id = str(d.get("post_id") or d.get("id"))

    if f"{BASELINE_TAG} media-post" not in existing_bodies:
        up_media = primary.upload_image("message_media", 77, 42, 168, 640, 800)
        c, r = primary.request(
            "POST",
            "/posts",
            {
                "body": f"{BASELINE_TAG} media-post Live CDN permit photo upload check.",
                "media_upload_id": up_media["file_id"],
                "media_url": up_media["url"],
                "media_type": "image",
                "category": "design",
                "visibility": "public",
            },
        )
        print(f"Created primary CDN media post status={c}")

    if f"{BASELINE_TAG} og-link-post" not in existing_bodies:
        c, r = primary.request(
            "POST",
            "/posts",
            {
                "body": f"{BASELINE_TAG} og-link-post Explore https://onvo.me for anonymous Q&A and threaded conversations.",
                "category": "tech",
                "visibility": "public",
            },
        )
        print(f"Created primary OG link post status={c}")

    # Peer post for timeline feed + replies/likes/bookmarks
    pcode, peer_posts_resp = peer.request("GET", f"/users/{peer_uid}/posts?limit=10")
    peer_posts = _extract_items(peer_posts_resp) if pcode == 200 else []
    peer_bodies = " ".join(str(p.get("body") or p.get("text") or "") for p in peer_posts)
    peer_post_id = str(peer_posts[0].get("post_id") or peer_posts[0].get("id")) if peer_posts else None
    if f"{BASELINE_TAG} peer-post" not in peer_bodies:
        c, r = peer.request(
            "POST",
            "/posts",
            {
                "body": f"{BASELINE_TAG} peer-post Live peer timeline card for cross-account engagement and thread detail verification.",
                "category": "tech",
                "visibility": "public",
            },
        )
        print(f"Created peer post status={c}")
        if c in (200, 201):
            d = r.get("data", r)
            peer_post_id = str(d.get("post_id") or d.get("id"))

    # Add deterministic reply, like, bookmark on the baseline [ONVO-QA] posts (idempotent)
    if primary_post_id and primary_post_id.isdigit():
        peer.request("POST", "/likes", {"post_id": int(primary_post_id)})
        tc, tresp = primary.request("GET", f"/posts/{primary_post_id}")
        thread_items = _extract_items(tresp) if tc == 200 else []
        has_peer_reply = any(f"{BASELINE_TAG} peer-reply" in str(m.get("body") or "") for m in thread_items)
        if not has_peer_reply:
            peer.request(
                "POST",
                f"/posts/{primary_post_id}/replies",
                {"body": f"{BASELINE_TAG} peer-reply Confirmed live threaded reply from peer account."},
            )
        primary.request("POST", "/bookmarks", {"post_id": int(primary_post_id)})
    if peer_post_id and peer_post_id.isdigit():
        primary.request("POST", "/likes", {"post_id": int(peer_post_id)})
        tc2, tresp2 = peer.request("GET", f"/posts/{peer_post_id}")
        thread_items2 = _extract_items(tresp2) if tc2 == 200 else []
        has_primary_reply = any(f"{BASELINE_TAG} primary-reply" in str(m.get("body") or "") for m in thread_items2)
        if not has_primary_reply:
            primary.request(
                "POST",
                f"/posts/{peer_post_id}/replies",
                {"body": f"{BASELINE_TAG} primary-reply Replying from primary QA account."},
            )

    # 4. Active stories (24h TTL) via real CDN permit upload + story comment
    sc, sresp = primary.request("GET", "/stories")
    stories = _extract_items(sresp) if sc == 200 else []
    has_primary_story = any(str((s.get("user") or {}).get("id") or s.get("user_id")) == p_uid for s in stories)
    has_peer_story = any(str((s.get("user") or {}).get("id") or s.get("user_id")) == peer_uid for s in stories)

    primary_story_id = None
    if not has_primary_story:
        up_story = primary.upload_image("story", 109, 61, 245, 720, 1280)
        c, r = primary.request(
            "POST",
            "/stories",
            {"upload_id": up_story["file_id"], "image_url": up_story["url"], "caption": f"{BASELINE_TAG} Live story parity check"},
        )
        print(f"Created primary story status={c}")
        if c in (200, 201):
            d = r.get("data", r)
            primary_story_id = str(d.get("id"))
    else:
        for s in stories:
            if str((s.get("user") or {}).get("id") or s.get("user_id")) == p_uid:
                primary_story_id = str(s.get("id"))
                break

    if not has_peer_story:
        up_pstory = peer.upload_image("story", 24, 130, 196, 720, 1280)
        c, r = peer.request(
            "POST",
            "/stories",
            {"upload_id": up_pstory["file_id"], "image_url": up_pstory["url"], "caption": f"{BASELINE_TAG} Peer live story"},
        )
        print(f"Created peer story status={c}")

    if primary_story_id and primary_story_id.isdigit():
        cc, _ = peer.request(
            "POST",
            f"/stories/{primary_story_id}/comments",
            {"body": f"{BASELINE_TAG} Great story! Live story comment check."},
        )
        print(f"Added peer story comment status={cc}")

    # 5. Live 2-account DM conversation (leaves an unread DM for badge verification)
    dc, dresp = primary.request("GET", f"/dms/{peer_uid}")
    dm_items = _extract_items(dresp) if dc == 200 else []
    if len(dm_items) < 2:
        primary.request("POST", "/dms", {"recipient_id": int(peer_uid), "body": f"{BASELINE_TAG} Hello from primary QA!"})
        c, _ = peer.request(
            "POST",
            "/dms",
            {"recipient_id": int(p_uid), "body": f"{BASELINE_TAG} Reply from peer with link https://onvo.me"},
        )
        print(f"Seeded live DM conversation status={c}")

    # 6. Inbound Inbox questions (anonymous + named)
    ic, iresp = primary.request("GET", "/posts/inbox?limit=10")
    inbox_items = _extract_items(iresp) if ic == 200 else []
    if len(inbox_items) < 2:
        c1, _ = peer.request(
            "POST",
            "/messages",
            {
                "recipient": int(p_uid),
                "body": f"{BASELINE_TAG} What is your favorite feature in ONVO KMP?",
                "is_anonymous": True,
            },
        )
        c2, _ = peer.request(
            "POST",
            "/messages",
            {
                "recipient": int(p_uid),
                "body": f"{BASELINE_TAG} Named question from peer for inbox card parity.",
                "is_anonymous": False,
            },
        )
        print(f"Seeded inbox questions anon={c1} named={c2}")

    final_status = primary.status()
    counts = final_status.get("counts", {})
    print(f"Seed complete! counts={json.dumps(counts)}")


def run_reset() -> None:
    p_id, p_pw, peer_id, peer_pw = _env_creds()
    primary = OnvoClient()
    peer = OnvoClient()
    primary.login(p_id, p_pw)
    peer.login(peer_id, peer_pw)
    p_uid = str(primary.status()["user"]["id"])
    removed = _cleanup_temp_items(primary, p_uid)
    _reset_preferences_and_profile(primary, peer)
    print(f"Reset complete: removed_temp_posts={removed}, restored profile/theme/language/blocked-words.")


def main() -> None:
    cmd = sys.argv[1] if len(sys.argv) > 1 else "seed"
    if cmd == "seed":
        run_seed()
    elif cmd in ("reset", "teardown"):
        run_reset()
    else:
        raise SystemExit(f"Unknown command: {cmd} (expected seed|reset|teardown)")


if __name__ == "__main__":
    main()
