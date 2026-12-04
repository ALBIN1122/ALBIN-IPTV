# Downloads the latest public Tamil and Malayalam playlists from iptv-org,
# removes paid channels and writes one combined playlist.
import re, urllib.request

LANGS = {"Tamil": "tam", "Malayalam": "mal"}
MIRRORS = [
    "https://iptv-org.github.io/iptv/languages/{}.m3u",
    "https://raw.githubusercontent.com/iptv-org/iptv/gh-pages/languages/{}.m3u",
]
DST = "tamil_live_tv.m3u"

# Paid channels (free copies are usually unofficial) and non-Tamil/Malayalam extras.
DROP = re.compile(
    r"Colors Tamil|Star Vijay|Vijay Takkar|Movies Now|History TV18|Nickelodeon|Travelxp|"
    r"Berita RTM|TV2 \(Malaysia\)|SVBC|MTA[67]|NDTV|DD Sports|Okey|meWATCH|"
    r"Asianet (HD|Cinema|Middle East|Movies|Plus)|Mazhavil Manorama|Surya|Flowers|"
    r"Amrita TV|Kairali (TV|We|Arabia)|Kappa TV|Safari TV", re.I)
MIN_CHANNELS = {"Tamil": 20, "Malayalam": 20}


def download(code):
    for url in MIRRORS:
        try:
            return urllib.request.urlopen(url.format(code), timeout=60).read().decode("utf-8").splitlines()
        except Exception as e:
            print("failed:", url.format(code), e)
    raise SystemExit("All sources failed; keeping the old playlist.")


out, seen = ["#EXTM3U"], set()
for lang, code in LANGS.items():
    lines, i, count = download(code), 0, 0
    while i < len(lines):
        if lines[i].startswith("#EXTINF"):
            block, j = [lines[i]], i + 1
            while j < len(lines) and not lines[j].startswith("#EXTINF"):
                if lines[j].strip():
                    block.append(lines[j])
                j += 1
            name, url = lines[i].split(",")[-1], block[-1]
            if not DROP.search(name) and url not in seen:
                seen.add(url)
                # Group as "Tamil - News", "Malayalam - Movies", ...
                block[0] = re.sub(r'group-title="([^"]*)"',
                                  lambda m: f'group-title="{lang} - {m.group(1).split(";")[0]}"', block[0])
                out += block
                count += 1
            i = j
        else:
            i += 1
    print(lang, "channels:", count)
    if count < MIN_CHANNELS[lang]:
        raise SystemExit(f"Too few {lang} channels; keeping the old playlist.")

open(DST, "w", encoding="utf-8").write("\n".join(out) + "\n")
