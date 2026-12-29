#!/usr/bin/env python3
"""Builds the Live TV channel list from public M3U lists.

Run from anywhere: python3 tools/livetv/build_channels.py
Needs the network and a logged in `gh` (to list playlist files in GitHub repos).
Writes the app asset channels.json (working streams only) and report.txt.
"""
import collections
import json
import pathlib
import re
import subprocess
import sys
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor

HERE = pathlib.Path(__file__).resolve().parent
OUTPUT = HERE.parents[1] / "hyper-tv-os/app/src/main/assets/channels.json"
REPORT = HERE / "report.txt"

UA = "Mozilla/5.0 (Linux; Android 14) ExoPlayerLib/1.8"
IO = "https://iptv-org.github.io/iptv/"
# (url, language or None)
SOURCES = [(IO + "languages/tam.m3u", "Tamil"), (IO + "languages/tel.m3u", "Telugu"),
           (IO + "languages/kan.m3u", "Kannada"), (IO + "languages/hin.m3u", "Hindi"),
           (IO + "countries/in.m3u", None), (IO + "categories/music.m3u", None),
           ("https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8", None)]
REPOS = ["prabhacap/IPTV", "naveenland4/News_Channels", "maniisme/IPTV-Tamil", "arunnivas85/IPTV-Tamil",
         "raghsss/TV", "Andy-10502/IPTV", "uvharris/Indian-IPTV", "kananinirav/Indian-IPTV-App"]
GROUPS = ["Tamil", "Telugu", "Kannada", "Hindi Music"]
PAID = re.compile(r"\b(sun|star|zee|colors|sony|gemini|maa|udaya|surya|ktv|jaya max|etv|vijay|sab|set|discovery|nick|pogo|cartoon|hbo|sports?|movies?|cinema|b4u|9xm|mtv|vh1|adithya|chutti|bigg boss|animal planet|history tv18|tata play|cn hd)\b", re.I)
UNSUPPORTED = re.compile(r"token=|hdnea|hdntl|\.mpd|youtube|/live/[^/]+/[^/]+/\d+"
                         # Portal logins tied to a device, and signed URLs copied from another viewer.
                         r"|[?&](?:device)?mac=|hdnts=|hmac=", re.I)
# Hosts and keys that point to restreams of paid or borrowed feeds.
BLOCKED = re.compile(r"jalworld|tataplay|tatasky|cdn\.jio\.com|githubusercontent\.com/amazeyourself|146\.59\.253\.52|psk=", re.I)
CREDENTIALS = re.compile(r"//[^/?#]*@|password=|auth=|wmsauthsign=|md5=|expires=", re.I)
ALLOWED_HEADERS = {"User-Agent", "Referer"}
# Free channels that the brand filter would drop, each tied to the host that was checked.
FREE = [(re.compile(n, re.I), h) for n, h in [
    (r"^9XM\b", "wiselp.wiseplayout.com"), (r"^DD Sports", "cdn.pishow.tv"),
    (r"^ETV ", ".cloudfront.net"), (r"^ETV ", ".akamaized.net"), (r"^History TV18", ".amagi.tv"),
    (r"^Zee (Kannada|Telugu) News", ".cloudfront.net"), (r"^Public Movies", "fta.ektv.in"),
    (r"^Roja Movies", "stream.rojatv.cloud"), (r"^Tamil Star TV", "acv.7starcloud.com")]]


def is_free(ch):
    host = urllib.parse.urlsplit(ch["url"]).hostname or ""
    return any(n.search(ch["name"]) and (host == h or h[0] == "." and host.endswith(h)) for n, h in FREE)


def get(url, headers=None, limit=3_000_000, timeout=12):
    req = urllib.request.Request(url, headers={"User-Agent": UA, **(headers or {})})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read(limit), r.geturl()


def repo_lists(repo):
    out = subprocess.run(["gh", "api", f"repos/{repo}/git/trees/HEAD?recursive=1", "-q", ".tree[].path"],
                         capture_output=True, text=True)
    if out.returncode:
        print(f"warning: could not list {repo}: {out.stderr.strip()}", file=sys.stderr)
        return []
    return [(f"https://raw.githubusercontent.com/{repo}/HEAD/{urllib.parse.quote(p)}", None)
            for p in out.stdout.splitlines() if p.lower().endswith((".m3u", ".m3u8"))][:8]


def parse(text):
    info, headers, drm = None, {}, False
    for line in text.splitlines():
        line = line.strip()
        if line.startswith("#EXTINF"):
            info = line
        elif line.startswith("#KODIPROP"):
            drm = True
        elif line.startswith("#EXTVLCOPT:http-"):
            k, _, v = line[len("#EXTVLCOPT:http-"):].partition("=")
            v = v.rsplit(f"#EXTVLCOPT:http-{k}=", 1)[-1]
            headers[{"user-agent": "User-Agent", "referrer": "Referer", "referer": "Referer"}.get(k.lower(), k)] = v
        elif line and not line.startswith("#"):
            # A URL line ends the entry. Options may come before or after #EXTINF.
            if info and line.startswith("http"):
                attrs = dict(re.findall(r'([\w-]+)="([^"]*)"', info))
                yield {"name": info.rsplit(",", 1)[-1].strip(), "attrs": attrs, "url": line,
                       "headers": headers, "drm": drm}
            info, headers, drm = None, {}, False


def language(ch, hint):
    if hint:
        return hint
    s = (ch["name"] + " " + ch["attrs"].get("group-title", "") + " " + ch["attrs"].get("tvg-language", "")).lower()
    for lang, pat in [("Tamil", "tamil"), ("Telugu", "telugu"), ("Kannada", "kannada"), ("Hindi", "hindi")]:
        if pat in s:
            return lang


def clean_name(n):
    return re.sub(r"\s*[\(\[].*?[\)\]]|[ⒼⓎⓈ]", "", n).strip()


def rejection(ch):
    """Why this stream must not be used, or None."""
    url = ch["url"]
    if ch.get("drm") or "|" in url or UNSUPPORTED.search(url) or CREDENTIALS.search(url):
        return "login/token/DRM/unsupported"
    if not ALLOWED_HEADERS.issuperset(ch["headers"]):
        return "unsupported header"
    if BLOCKED.search(url):
        return "blocked host"


def select(sources):
    """Filters [(url, language or None, parsed items)] into (channels to test, skipped)."""
    seen, chosen, skipped = set(), [], []
    music_urls = set()
    for url, hint, items in sources:
        if url.endswith("categories/music.m3u"):
            music_urls = {c["url"] for c in items}
        for ch in items:
            lang = language(ch, hint)
            if not lang or ch["url"] in seen:
                continue
            music = "music" in (ch["attrs"].get("group-title", "") + ch["name"]).lower() or ch["url"] in music_urls
            if lang == "Hindi" and not music:
                continue
            reason = rejection(ch)
            if reason:
                skipped.append({"name": ch["name"], "reason": reason})
                continue
            if PAID.search(ch["name"]) and not is_free(ch):
                skipped.append({"name": ch["name"], "reason": "paid brand"})
                continue
            seen.add(ch["url"])
            chosen.append({"name": clean_name(ch["name"]), "group": "Hindi Music" if lang == "Hindi" else lang,
                           "logo": ch["attrs"].get("tvg-logo", ""), "url": ch["url"], "headers": ch["headers"]})
    return chosen, skipped


def merge(channels):
    """One numbered entry per group and name, each with all of its stream URLs."""
    entries = {}
    for ch in channels:
        name = clean_name(ch["name"])
        entry = entries.setdefault((ch["group"], name.casefold()),
                                   {"number": 0, "name": name, "group": ch["group"], "logo": "", "sources": []})
        entry["logo"] = entry["logo"] or ch["logo"]
        if all(s["url"] != ch["url"] for s in entry["sources"]):
            entry["sources"].append({"url": ch["url"], "headers": ch["headers"]})
    out = sorted(entries.values(), key=lambda e: (GROUPS.index(e["group"]), e["name"].casefold()))
    for number, entry in enumerate(out, 1):
        entry["number"] = number
    return out


def probe(url, headers, depth=0):
    """True only if real media bytes come back."""
    data, final = get(url, headers, limit=400_000)
    if data.lstrip().startswith(b"#EXTM3U"):
        lines = data.decode("utf-8", "ignore").splitlines()
        uris = [l.strip() for l in lines if l.strip() and not l.startswith("#")]
        if not uris or depth > 2 or any("#EXT-X-ENDLIST" in l for l in lines) or any("METHOD=SAMPLE-AES" in l for l in lines):
            return False
        master = any(l.startswith("#EXT-X-STREAM-INF") for l in lines)
        return probe(urllib.parse.urljoin(final, uris[0] if master else uris[-1]), headers, depth + 1)
    head = data[:600].lower()
    if len(data) < 20_000 or b"<html" in head or b"<!doctype" in head:
        return False
    return data[0] == 0x47 or data[4:8] in (b"ftyp", b"styp", b"moof") or data[:3] == b"ID3" or depth > 0


def test(ch):
    for _ in range(2):
        try:
            if probe(ch["url"], ch["headers"]):
                return True
        except Exception:
            pass
    return False


def redact(url):
    """Drops the login, query and fragment so the report never holds credentials."""
    parts = urllib.parse.urlsplit(url)
    return urllib.parse.urlunsplit((parts.scheme, parts.netloc.rsplit("@", 1)[-1], parts.path, "", ""))


def report(per_source, skipped, dead):
    lines = ["Sources (entries read)"]
    lines += [f"  {count}  {url}" for url, count in per_source.items()]
    lines += ["", f"Dead streams ({len(dead)})"]
    lines += sorted(f"  {c['group']} | {c['name']} | {redact(c['url'])}" for c in dead)
    lines += ["", f"Skipped streams ({len(skipped)}), URLs left out on purpose"]
    lines += sorted(f"  {s['reason']} | {s['name']}" for s in skipped)
    return "\n".join(lines) + "\n"


def main():
    per_source, loaded = {}, []
    for url, hint in SOURCES + [s for r in REPOS for s in repo_lists(r)]:
        try:
            items = list(parse(get(url, limit=30_000_000, timeout=60)[0].decode("utf-8", "ignore")))
        except Exception as e:
            per_source[url] = f"failed: {e}"
            continue
        per_source[url] = len(items)
        loaded.append((url, hint, items))
    chosen, skipped = select(loaded)

    with ThreadPoolExecutor(24) as pool:
        results = list(zip(chosen, pool.map(test, chosen)))
    channels = merge([c for c, ok in results if ok])
    dead = [c for c, ok in results if not ok]

    REPORT.write_text(report(per_source, skipped, dead), encoding="utf-8")
    counts = collections.Counter(c["group"] for c in channels)
    print("tested", len(chosen), "dead", len(dead), "skipped", len(skipped))
    for group in GROUPS:
        print(group, "channels", counts[group],
              "streams", sum(len(c["sources"]) for c in channels if c["group"] == group))
    empty = [g for g in GROUPS if not counts[g]]
    if empty:
        sys.exit(f"no working channels for {', '.join(empty)}; {OUTPUT.name} left unchanged")
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_text(json.dumps(channels, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
