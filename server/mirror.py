#!/usr/bin/env python3
"""Keeps a copy of the GameReader voice packs and writes an index.json that points at it.

Usage: mirror.py ROOT PUBLIC_URL
ROOT/public is what the web server shows. Files carry their checksum in the path, so a path never changes
its content and can be cached for good. Only packs that match their checksum get into the index.
"""
import concurrent.futures
import hashlib
import json
import os
import re
import shutil
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

from blake3 import blake3

SOURCE = "https://voicepack.gamereader.pl/"
AGENT = "Mozilla/5.0 (compatible; pack-mirror/1.0)"
KEEP_FREE = 40_000_000_000
LARGEST = 10_000_000_000
# Cloudflare stores files up to 512 MB. It tries to store a larger .zip too and then ignores the first request to
# go on with a broken download, so larger packs get an ending that it leaves alone.
CACHEABLE = 500_000_000
# A replaced file stays this long, for phones that are still downloading it or hold an older index.
GRACE = 7 * 86400


def log(*a):
    print(time.strftime("%Y-%m-%d %H:%M:%S"), *a, flush=True)


def fetch(url, headers=None):
    if not url.startswith(SOURCE):
        raise ValueError(f"unexpected address {url}")
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": AGENT, **(headers or {})}), timeout=60)


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".tmp")
    tmp.write_bytes(data)
    os.replace(tmp, path)


def pack_path(p):
    name = re.sub(r"[^A-Za-z0-9._-]+", "-", p["download_url"].rsplit("/", 1)[1]).lstrip(".-")
    if p["file_size_bytes"] > CACHEABLE:
        name = name.removesuffix(".zip") + ".voicepack"
    return f"packs/{p['checksum'][:16]}/{name}"


def get_pack(p, public, parts):
    """Downloads one pack, going on from where an earlier attempt stopped."""
    target, size = public / pack_path(p), p["file_size_bytes"]
    if target.exists() and target.stat().st_size == size:
        return
    if shutil.disk_usage(public).free - size < KEEP_FREE:
        raise OSError("not enough free disk space")
    part = parts / p["checksum"]
    for attempt in range(4):
        have = part.stat().st_size if part.exists() else 0
        if have > size:
            part.unlink()
            have = 0
        if have < size:
            try:
                with fetch(p["download_url"], {"Range": f"bytes={have}-"} if have else None) as r, \
                        open(part, "ab" if r.status == 206 else "wb") as f:
                    left = size - (have if r.status == 206 else 0) + 1
                    while left > 0 and (block := r.read(min(left, 1 << 20))):
                        f.write(block)
                        left -= len(block)
            except OSError as e:
                log("  retry", p["name"], e)
                time.sleep(5 * (attempt + 1))
                continue
        if part.stat().st_size < size:
            continue
        h = blake3()
        with open(part, "rb") as f:
            while block := f.read(1 << 22):
                h.update(block)
        if part.stat().st_size == size and h.hexdigest() == p["checksum"]:
            target.parent.mkdir(parents=True, exist_ok=True)
            os.replace(part, target)
            log("  got", p["name"], p["version"], f"{size / 1e6:.0f} MB")
            return
        part.unlink()
        log("  checksum differs", p["name"])
    raise OSError("could not download")


def get_cover(p, public, covers):
    """Returns the path of the cover; asks the source only whether it has changed."""
    url = p["cover_url"]
    old = covers.get(url)
    if old and not (public / old["path"]).exists():
        old = None
    try:
        with fetch(url, {"If-None-Match": old["etag"]} if old and old["etag"] else None) as r:
            data, etag = r.read(20_000_000), r.headers.get("ETag")
    except urllib.error.HTTPError as e:
        if e.code == 304:
            return old["path"]
        raise
    if not data.startswith(b"\xff\xd8") and not data.startswith(b"\x89PNG") and data[8:12] != b"WEBP":
        raise ValueError("cover is not a picture")
    path = f"covers/{hashlib.sha256(data).hexdigest()[:20]}.jpg"
    if not (public / path).exists():
        write(public / path, data)
    covers[url] = {"etag": etag, "path": path}
    return path


def valid(p):
    return (re.fullmatch(r"[0-9a-zA-Z-]{1,64}", p["id"]) and re.fullmatch(r"[0-9a-f]{64}", p["checksum"])
            and p["download_url"].startswith(SOURCE) and p["cover_url"].startswith(SOURCE)
            and 0 < p["file_size_bytes"] < LARGEST)


def clean(public, used, orphans):
    now = time.time()
    for f in [f for d in ("packs", "covers") for f in (public / d).rglob("*") if f.is_file()]:
        name = f.relative_to(public).as_posix()
        if name in used:
            orphans.pop(name, None)
        elif now - orphans.setdefault(name, now) > GRACE:
            f.unlink()
            orphans.pop(name)
            log("  removed", name)
            if not any(f.parent.iterdir()):
                f.parent.rmdir()


def main():
    root, base = Path(sys.argv[1]), sys.argv[2].rstrip("/") + "/"
    public, parts = root / "public", root / "parts"
    for d in (public, parts):
        d.mkdir(parents=True, exist_ok=True)
    state_file, index_file = root / "state.json", public / "index.json"
    state = json.loads(state_file.read_text()) if state_file.exists() else {"covers": {}, "orphans": {}}
    before = {p["id"]: p for p in json.loads(index_file.read_text("utf8"))["voice_packs"]} if index_file.exists() else {}

    with fetch(SOURCE + "index.json") as r:
        index = json.load(r)
    packs = [p for p in index["voice_packs"] if valid(p)]
    if len(packs) < len(before) * 0.8:
        sys.exit(f"The source lists only {len(packs)} packs, we have {len(before)}. Nothing changed.")
    log(f"{len(packs)} packs, {sum(p['file_size_bytes'] for p in packs) / 1e9:.1f} GB")

    def one(p):
        try:
            get_pack(p, public, parts)
            cover = get_cover(p, public, state["covers"])
            return {**p, "download_url": base + pack_path(p), "cover_url": base + cover, "origin_url": p["download_url"]}
        except (OSError, ValueError) as e:
            log("  FAILED", p["name"], e)
            return before.get(p["id"])  # the previous version is still here

    with concurrent.futures.ThreadPoolExecutor(3) as pool:
        ours = [p for p in pool.map(one, sorted(packs, key=lambda p: p["file_size_bytes"])) if p]
    failed = len(packs) - sum(p.get("origin_url") is not None and p["checksum"] == q["checksum"]
                              for p in ours for q in packs if q["id"] == p["id"])

    index["voice_packs"] = ours
    write(index_file, json.dumps(index, ensure_ascii=False).encode())
    used = {p[k][len(base):] for p in ours for k in ("download_url", "cover_url")}
    clean(public, used, state["orphans"])
    write(state_file, json.dumps(state).encode())
    log(f"done: {len(ours)} packs in the index, {failed} not up to date")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
