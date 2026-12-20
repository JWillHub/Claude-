"""Downloads the Wikimedia Commons photos named in resource-map/photos/wanted.txt
(1000px wide) and records each one's author and license in credits.json.
Photos already downloaded are kept; it waits between requests to be polite."""
import json, os, re, time, urllib.parse, urllib.request, html
UA = {"User-Agent": "community-resource-map/1.0 (github actions; small nonprofit-style app)"}
names = [l.strip() for l in open("resource-map/photos/wanted.txt") if l.strip()]
try: old = {c["title"]: c for c in json.load(open("resource-map/photos/credits.json"))}
except Exception: old = {}
def get(url, tries=4):
    for t in range(tries):
        try: return urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60).read()
        except urllib.error.HTTPError as e:
            if e.code == 429 and t < tries - 1: time.sleep(10 * (t + 1)); continue
            raise
credits = []
for i, n in enumerate(names, 1):
    out = f"resource-map/photos/p{i}.jpg"
    if n in old and os.path.exists(out):
        credits.append(old[n]); continue
    try:
        time.sleep(3)
        q = urllib.parse.urlencode({"action": "query", "titles": "File:" + n, "prop": "imageinfo",
            "iiprop": "url|extmetadata|size", "iiurlwidth": "1000", "format": "json"})
        r = json.loads(get("https://commons.wikimedia.org/w/api.php?" + q))
        page = next(iter(r["query"]["pages"].values()))
        ii = page["imageinfo"][0]; md = ii.get("extmetadata", {})
        strip = lambda s: html.unescape(re.sub("<[^>]+>", "", s or "")).strip()
        time.sleep(2)
        open(out, "wb").write(get(ii.get("thumburl") or ii["url"]))
        credits.append({"file": f"p{i}.jpg", "title": n, "author": strip(md.get("Artist", {}).get("value")),
            "license": strip(md.get("LicenseShortName", {}).get("value")), "page": ii.get("descriptionurl"),
            "w": ii.get("thumbwidth") or ii.get("width"), "h": ii.get("thumbheight") or ii.get("height")})
        print("ok", n)
    except Exception as e:
        print("FAILED", n, e)
json.dump(credits, open("resource-map/photos/credits.json", "w"), indent=1)
