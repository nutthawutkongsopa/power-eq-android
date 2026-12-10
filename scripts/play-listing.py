#!/usr/bin/env python3
"""
Push the Play store listing (text from store/listing.md, images from store/) via the Android Publisher API.
Same service account / auth as play-upload.py.

  scripts/play-listing.py --dry-run   # parse + show what would be sent
  scripts/play-listing.py             # replace listing text + icon, feature graphic, phone screenshots
"""
import argparse, importlib.util, json, pathlib, re, sys, urllib.error, urllib.request

HERE = pathlib.Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("play_upload", HERE / "play-upload.py")
pu = importlib.util.module_from_spec(spec); spec.loader.exec_module(pu)
STORE = pu.ROOT / "store"
LANG = "en-US"  # the app's default listing language


def listing(md: str) -> dict:
    sec = md.split("## English (en-US)", 1)[1].split("\n## ", 1)[0]
    title = re.search(r"\*\*App name \(≤30\):\*\* (.+)", sec).group(1).strip()
    short = sec.split("**Short description (≤80):**\n", 1)[1].split("\n", 1)[0].strip()
    full = sec.split("**Full description:**\n", 1)[1].strip()
    assert len(title) <= 30 and len(short) <= 80 and len(full) <= 4000, (len(title), len(short), len(full))
    return {"language": LANG, "title": title, "shortDescription": short, "fullDescription": full}


IMAGES = {  # Play imageType → files (replaced as a set)
    "icon": [STORE / "icon-512.png"],
    "featureGraphic": [STORE / "play/feature-graphic.png"],
    "phoneScreenshots": sorted((STORE / "play").glob("phone-*.png")),
}


def upload_png(tok: str, url: str, path: pathlib.Path):
    req = urllib.request.Request(url, data=path.read_bytes(), method="POST",
                                 headers={"Authorization": f"Bearer {tok}", "Content-Type": "image/png"})
    try:
        with urllib.request.urlopen(req, timeout=300) as r: return json.load(r)
    except urllib.error.HTTPError as e:
        sys.exit(f"upload {path.name} → HTTP {e.code}\n{e.read().decode(errors='replace')}")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--key", default=str(pathlib.Path.home() / "Android/keys/play-service-account.json"))
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()
    body = listing((STORE / "listing.md").read_text())
    print(f"{LANG}: title={body['title']!r} short={len(body['shortDescription'])} full={len(body['fullDescription'])} chars")
    for t, files in IMAGES.items():
        assert files and all(f.is_file() for f in files), t
        print(f"  {t}: {', '.join(f.name for f in files)}")
    if a.dry_run: return

    tok = pu.token(json.loads(pathlib.Path(a.key).expanduser().read_text()))
    edit = pu.call(tok, "POST", f"{pu.API}/edits", body={})["id"]
    base = f"edits/{edit}/listings/{LANG}"
    pu.call(tok, "PUT", f"{pu.API}/{base}", body=body)
    for t, files in IMAGES.items():
        pu.call(tok, "DELETE", f"{pu.API}/{base}/{t}")
        for f in files: upload_png(tok, f"{pu.UPLOAD}/{base}/{t}?uploadType=media", f)
    pu.call(tok, "POST", f"{pu.API}/edits/{edit}:commit")
    print("✓ listing committed")


if __name__ == "__main__":
    main()
