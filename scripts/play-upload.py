#!/usr/bin/env python3
"""
Upload the release bundle to a Google Play track via the Android Publisher API.
Service-account auth, Python stdlib + the openssl CLI only (no Google client libraries).

  ./gradlew bundleRelease
  scripts/play-upload.py --list                                  # track names
  scripts/play-upload.py --track alpha --notes-th "…" --notes-en "…"   # draft release (review + send in Console)
  scripts/play-upload.py --track alpha --status completed …      # roll out (sends for review)

Key: ~/Android/keys/play-service-account.json (outside the repo), or --key / $PLAY_SERVICE_ACCOUNT.
"""
import argparse, base64, json, os, pathlib, re, subprocess, sys, tempfile, time, urllib.error, urllib.parse, urllib.request

PKG = "com.powereq.app"
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PKG}"
UPLOAD = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PKG}"
ROOT = pathlib.Path(__file__).resolve().parent.parent
AAB = ROOT / "eq/build/outputs/bundle/release/eq-release.aab"


def b64(b: bytes) -> bytes:
    return base64.urlsafe_b64encode(b).rstrip(b"=")


def jwt(sa: dict, now: int) -> bytes:
    """RS256 JWT for the OAuth token exchange, signed with openssl (key only ever in a 0600 temp file)."""
    head = b64(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
    claim = b64(json.dumps({"iss": sa["client_email"], "scope": "https://www.googleapis.com/auth/androidpublisher",
                            "aud": sa["token_uri"], "iat": now, "exp": now + 3600}).encode())
    msg = head + b"." + claim
    with tempfile.NamedTemporaryFile("w", suffix=".pem") as k:  # created 0600
        k.write(sa["private_key"]); k.flush()
        sig = subprocess.run(["openssl", "dgst", "-sha256", "-sign", k.name], input=msg, capture_output=True, check=True).stdout
    return msg + b"." + b64(sig)


def token(sa: dict) -> str:
    body = urllib.parse.urlencode({"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
                                   "assertion": jwt(sa, int(time.time())).decode()}).encode()
    with urllib.request.urlopen(urllib.request.Request(sa["token_uri"], body)) as r:
        return json.load(r)["access_token"]


def call(tok: str, method: str, url: str, body=None, data: bytes | None = None):
    headers = {"Authorization": f"Bearer {tok}"}
    if body is not None:
        data = json.dumps(body).encode(); headers["Content-Type"] = "application/json"
    elif data is not None:
        headers["Content-Type"] = "application/octet-stream"
    req = urllib.request.Request(url, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=600) as r:
            raw = r.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        sys.exit(f"{method} {url.replace(API, '').replace(UPLOAD, '')} → HTTP {e.code}\n{e.read().decode(errors='replace')}")


def version_name() -> str:
    m = re.search(r'versionName = "([^"]+)"', (ROOT / "eq/build.gradle.kts").read_text())
    return m.group(1) if m else "?"


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--key", default=os.environ.get("PLAY_SERVICE_ACCOUNT", str(pathlib.Path.home() / "Android/keys/play-service-account.json")))
    ap.add_argument("--list", action="store_true", help="print the app's tracks and their releases, change nothing")
    ap.add_argument("--track", help="e.g. internal | alpha (closed testing) | beta | production | a custom closed track name")
    ap.add_argument("--status", default="draft", choices=["draft", "completed"], help="draft (default) = finish it in Play Console")
    ap.add_argument("--notes-th", default="")
    ap.add_argument("--notes-en", default="")
    ap.add_argument("--aab", default=str(AAB))
    a = ap.parse_args()
    if not a.list and not a.track:
        ap.error("--track is required (see --list)")

    key = pathlib.Path(a.key).expanduser()
    if not key.is_file():
        sys.exit(f"service account key not found: {key} (see the setup steps in the wiki / --key)")
    sa = json.loads(key.read_text())
    tok = token(sa)
    edit = call(tok, "POST", f"{API}/edits", body={})["id"]

    if a.list:
        for t in call(tok, "GET", f"{API}/edits/{edit}/tracks").get("tracks", []):
            rel = ", ".join(f"{r.get('name', '?')} {r.get('versionCodes', [])} {r.get('status')}" for r in t.get("releases", []))
            print(f"{t['track']:<20} {rel or '-'}")
        call(tok, "DELETE", f"{API}/edits/{edit}")
        return

    aab = pathlib.Path(a.aab)
    print(f"uploading {aab.name} ({aab.stat().st_size / 1e6:.1f} MB)…")
    code = call(tok, "POST", f"{UPLOAD}/edits/{edit}/bundles?uploadType=media", data=aab.read_bytes())["versionCode"]
    notes = [n for n in ({"language": "th", "text": a.notes_th}, {"language": "en-US", "text": a.notes_en}) if n["text"]]
    release = {"name": version_name(), "versionCodes": [str(code)], "status": a.status, **({"releaseNotes": notes} if notes else {})}
    call(tok, "PUT", f"{API}/edits/{edit}/tracks/{a.track}", body={"track": a.track, "releases": [release]})
    call(tok, "POST", f"{API}/edits/{edit}:commit")
    print(f"✓ {release['name']} (versionCode {code}) → track '{a.track}' as {a.status}")


if __name__ == "__main__":
    main()
