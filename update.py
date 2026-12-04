# Downloads the latest public Tamil playlist from iptv-org and removes paid channels.
import re, urllib.request

SOURCES = [
    "https://iptv-org.github.io/iptv/languages/tam.m3u",
    "https://raw.githubusercontent.com/iptv-org/iptv/gh-pages/languages/tam.m3u",
]
DST = "tamil_live_tv.m3u"
DROP = re.compile(r"Colors Tamil|Star Vijay|Vijay Takkar|Movies Now|History TV18|Nickelodeon|"
                  r"Travelxp|Berita RTM|TV2 \(Malaysia\)|SVBC|MTA[67]|NDTV|DD Sports|Okey", re.I)

lines = None
for src in SOURCES:
    try:
        lines = urllib.request.urlopen(src, timeout=60).read().decode("utf-8").splitlines()
        break
    except Exception as e:
        print("failed:", src, e)
if lines is None:
    raise SystemExit("All sources failed; keeping the old playlist.")
out, i = ["#EXTM3U"], 0
while i < len(lines):
    if lines[i].startswith("#EXTINF"):
        block, j = [lines[i]], i + 1
        while j < len(lines) and not lines[j].startswith("#EXTINF"):
            if lines[j].strip():
                block.append(lines[j])
            j += 1
        if not DROP.search(lines[i].split(",")[-1]):
            out += block
        i = j
    else:
        i += 1

if len(out) < 20:
    raise SystemExit("Too few channels downloaded; keeping the old playlist.")
open(DST, "w", encoding="utf-8").write("\n".join(out) + "\n")
print("channels:", sum(l.startswith("#EXTINF") for l in out))
