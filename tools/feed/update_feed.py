#!/usr/bin/env python3
"""1.6.3: point the macOS or Linux entry of the update feed (docs/updates.json
and UPDATES.json) at the packages of release $TAG — only when they are on
the release — with size and SHA-256 from the release's SHA256SUMS file.

    REPO=owner/name TAG=v1.6.3 GH_TOKEN=… python3 tools/feed/update_feed.py macos|linux

Commits and pushes to main; on a push race it resets to origin/main and
applies the change again (the Windows feed job and sync-update-feed.yml
write the same files)."""
import json, os, re, subprocess, sys, time, urllib.request

platform = sys.argv[1]
repo, tag, token = os.environ["REPO"], os.environ["TAG"], os.environ["GH_TOKEN"]
ver = re.sub(r"^[vV]", "", tag)


def get(url, raw=False):
    req = urllib.request.Request(url, headers={
        "Authorization": f"Bearer {token}", "User-Agent": "MatraKi-Feed",
        "Accept": "application/octet-stream" if raw else "application/vnd.github+json"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


rel = json.loads(get(f"https://api.github.com/repos/{repo}/releases/tags/{tag}"))
assets = {a["name"]: a for a in rel.get("assets", [])}


def find(pred):
    return next((a for n, a in assets.items() if pred(n.lower())), None)


def sums_of(asset):
    out = {}
    if not asset:
        return out
    for line in get(asset["url"], raw=True).decode("utf-8").splitlines():
        m = re.match(r"^([0-9a-fA-F]{64})\s+\*?(.+)$", line.strip())
        if m:
            out[m.group(2).strip()] = m.group(1).lower()
    return out


if platform == "macos":
    main = find(lambda n: n.endswith("-macos.dmg") and ver in n)
    sums_asset = find(lambda n: "macos-sha256sums" in n)
elif platform == "linux":
    main = find(lambda n: n.endswith("_amd64.deb") and ver in n)
    sums_asset = find(lambda n: "linux-sha256sums" in n)
else:
    raise SystemExit("usage: update_feed.py macos|linux")
if not main:
    raise SystemExit(f"no {platform} package for {ver} on the release yet; feed left as it is")
sums = sums_of(sums_asset)
sha = sums.get(main["name"], "")
if not sha:
    raise SystemExit(f"{main['name']} is not in the SHA256SUMS file; feed left as it is")


def apply():
    for path in ("docs/updates.json", "UPDATES.json"):
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
        e = data.setdefault("updates", {}).setdefault(platform, {})
        e["open-url"] = "https://sojibcreates-maker.github.io/MatraKi-Keyboard/#downloads"
        e["latest-version"] = ver
        e["download-url"] = main["browser_download_url"]
        e["download-size"] = main.get("size", 0)
        e["download-sha256"] = sha
        e["checksums-url"] = sums_asset["browser_download_url"] if sums_asset else ""
        if platform == "linux":
            app = find(lambda n: n.endswith("-x86_64.appimage") and ver in n)
            rpm = find(lambda n: n.endswith(".x86_64.rpm") and ver in n)
            e["appimage-url"] = app["browser_download_url"] if app else ""
            e["appimage-sha256"] = sums.get(app["name"], "") if app else ""
            e["rpm-url"] = rpm["browser_download_url"] if rpm else ""
            e["rpm-sha256"] = sums.get(rpm["name"], "") if rpm else ""
            e["changelog"] = f"MatraKi v{ver} for Linux (fcitx5 / IBus, .deb, .rpm, AppImage)"
        else:
            e["changelog"] = f"MatraKi v{ver} for macOS (Apple silicon, ad-hoc signed)"
        with open(path, "w", encoding="utf-8") as f:
            json.dump(data, f, ensure_ascii=False, indent=2)


def git(*args, check=True):
    return subprocess.run(["git", *args], check=check)


git("config", "user.name", "github-actions[bot]")
git("config", "user.email", "github-actions[bot]@users.noreply.github.com")
for attempt in range(6):
    apply()
    git("add", "docs/updates.json", "UPDATES.json")
    if subprocess.run(["git", "diff", "--cached", "--quiet"]).returncode == 0:
        print(f"{platform} feed already at {ver}")
        break
    git("commit", "-m", f"chore(release): {platform} update feed for {tag}")
    if subprocess.run(["git", "push", "origin", "HEAD:main"]).returncode == 0:
        print(f"{platform} feed -> {ver} {main['name']} {sha}")
        break
    time.sleep(5 + attempt * 5)
    git("fetch", "origin", "main")
    git("reset", "--hard", "origin/main")
else:
    raise SystemExit("could not push the feed")
