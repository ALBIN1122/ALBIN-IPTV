# Downloads the latest public Tamil, Malayalam, kids, wrestling, documentary and sports playlists from iptv-org,
# removes paid channels and writes one combined playlist.
import re, urllib.request

# Group name -> iptv-org list. Kids comes from the worldwide kids category.
LISTS = {"Tamil": "languages/tam", "Malayalam": "languages/mal", "Kids": "categories/kids",
         "Wrestling": "index", "Documentary": "index",
         "Sports": "index"}
MIRRORS = [
    "https://iptv-org.github.io/iptv/{}.m3u",
    "https://raw.githubusercontent.com/iptv-org/iptv/gh-pages/{}.m3u",
]
DST = "tamil_live_tv.m3u"

# Paid channels (free copies are usually unofficial) and non-Tamil/Malayalam extras.
DROP = re.compile(
    r"Colors Tamil|Star Vijay|Vijay Takkar|Movies Now|History TV18|Nickelodeon|Travelxp|"
    r"Berita RTM|TV2 \(Malaysia\)|SVBC|MTA[67]|NDTV|DD Sports|Okey|meWATCH|"
    r"Asianet (HD|Cinema|Middle East|Movies|Plus)|Mazhavil Manorama|Surya|Flowers|"
    r"Amrita TV|Kairali (TV|We|Arabia)|Kappa TV|Safari TV", re.I)
MIN_CHANNELS = {"Tamil": 20, "Malayalam": 20, "Kids": 10, "Wrestling": 1, "Documentary": 5, "Sports": 5}

# Wrestling: free official channels, picked by their iptv-org id. (WWE has no free channel.)
WRESTLING_IDS = re.compile(r'tvg-id="(TNAWrestlingChannel\.pl|FightNetwork\.ca)@')

# Kids: keep only English-speaking and Indian channels, without pay-TV brands.
KIDS_COUNTRIES = re.compile(r'tvg-id="[^"]*\.(in|us|uk|au|ca|ie|nz|sg|lk)@')
KIDS_DROP = re.compile(
    r"Cartoon Network|Cartoonito|Disney|Boomerang|Discovery Kids|Starz|BabyFirst|BabyTV|JimJam|"
    r"Tooncast|Pop Up|MBC ?3|Hasbro|CBBC|CBeebies|TeenNick|Nicktoons \(|Nick Jr\. \(|"
    r"Nickelodeon \(|Nickelodeon (Asia|Latin|en|Clasico|Classico|Teen|Toons)|"
    r"Latin|LatAm|Spanish|Brazil|\bBR\b|\b(ES|FR|IT)\b|Esponja|eponge|Lenda|Leyenda|Tortues|"
    r"Turma|Reino|Oggy e|Canal Infantil|Turkiye|Super!|Detective Conan France|Inazuma", re.I)


# Documentary / nature / science: free official channels, picked by iptv-org id.
# (Discovery, Nat Geo, Animal Planet, History and BBC Earth are paid and not included.)
DOC_IDS = re.compile(r'tvg-id="(' + "|".join([
    r"LoveNature\.ca@(SD|HD)", r"NatureTime\.ca@(SD|UK)", r"RealWild\.uk@SD", r"LovePets\.ca@US",
    r"SamsungWildlife\.us@SD", r"MagellanTVNow\.us@SD", r"DocumentaryPlus\.us@US", r"Docurama\.us@SD",
    r"HistoryHit\.uk@SD", r"TrueHistory\.us@SD", r"BloombergOriginals\.us@US", r"CNAOriginals\.sg@SD",
    r"DocuBayTV\.in@SD", r"PlutoTVScience\.us@US", r"PlutoTVHistory\.us@US",
    r"SmithsonianChannelSelects\.us@SD", r"PopularScience\.us@SD", r"Getfactual\.us@UK",
    r"Unidentified\.us@SD", r"PBSTravel\.us@SD", r"Journy\.us@SD", r"DroneTV\.us@SD",
    r"PlutoTVAdventure\.us@US", r"Atlas\.us@SD", r"DangerTV\.us@SD",
]) + r')"')


# Sports: free official channels, picked by iptv-org id.
# (Star Sports, Sony Sports, ESPN, Sky, beIN, DAZN, Willow and similar are paid and not included.)
SPORTS_IDS = re.compile(r'tvg-id="(' + "|".join([
    r"DDSports\.in@(SD|HD)", r"Kabaddi24x7\.in@SD", r"CricketGold\.au@SD",
    r"FIFAPlus\.uk@English", r"FIFAPlusWomen\.uk@English", r"EurovisionSport\.uk@Europe",
    r"CBSSportsHQ\.us@SD", r"GolazoNetwork\.us@SD", r"NBCSportsNOW\.us@SD", r"NFLChannel\.us@SD",
    r"MLB\.us@SD", r"PGATour\.us@SD", r"FuboSportsNetwork\.us@SD", r"Stadium\.us@SD",
    r"SportsGrid\.us@SD", r"Overtime\.us@SD", r"PFLMMA\.us@SD", r"BellatorMMA\.us@SD",
    r"FITE247\.us@SD", r"Unbeaten\.us@SD", r"SwerveSports\.us@SD", r"SwerveCombat\.us@SD",
    r"RallyTV\.us@SD", r"RacerNetwork\.us@SD", r"WorldPokerTour\.us@US", r"TennisChannel2\.us@SD",
    r"StrongmanChampionsLeague\.uk@SD", r"MonsterJam\.us@SD", r"AmericanNinjaWarrior\.us@SD",
    r"PlutoTVCompetition\.us@SD", r"ACCDigitalNetwork\.us@SD", r"Racingcom\.au@SD", r"GamePlus\.ca@SD",
]) + r')"')


def download(code):
    for url in MIRRORS:
        try:
            return urllib.request.urlopen(url.format(code), timeout=60).read().decode("utf-8").splitlines()
        except Exception as e:
            print("failed:", url.format(code), e)
    raise SystemExit("All sources failed; keeping the old playlist.")


out, seen = ["#EXTM3U"], set()
for lang, code in LISTS.items():
    lines, i, count = download(code), 0, 0
    while i < len(lines):
        if lines[i].startswith("#EXTINF"):
            block, j = [lines[i]], i + 1
            while j < len(lines) and not lines[j].startswith("#EXTINF"):
                if lines[j].strip():
                    block.append(lines[j])
                j += 1
            name, url = lines[i].split(",")[-1], block[-1]
            keep = url not in seen and (lang not in ("Tamil", "Malayalam") or not DROP.search(name))
            if lang == "Wrestling":
                keep = keep and WRESTLING_IDS.search(lines[i])
            if lang == "Documentary":
                keep = keep and DOC_IDS.search(lines[i])
            if lang == "Sports":
                keep = keep and SPORTS_IDS.search(lines[i])
            if lang == "Kids":
                keep = keep and KIDS_COUNTRIES.search(lines[i]) and not KIDS_DROP.search(name)
            if keep:
                seen.add(url)
                # Group as "Tamil - News", "Malayalam - Movies", ...
                block[0] = re.sub(r'group-title="([^"]*)"',
                                  lambda m: f'group-title="{lang} - {m.group(1).split(";")[0]}"' if lang not in ("Kids", "Wrestling", "Documentary", "Sports")
                                  else f'group-title="{lang}"', block[0])
                out += block
                count += 1
            i = j
        else:
            i += 1
    print(lang, "channels:", count)
    if count < MIN_CHANNELS[lang]:
        raise SystemExit(f"Too few {lang} channels; keeping the old playlist.")

open(DST, "w", encoding="utf-8").write("\n".join(out) + "\n")
