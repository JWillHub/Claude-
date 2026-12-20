"""Downloads the Wikimedia Commons photos named in resource-map/photos/wanted.txt
(1000px wide) and records each one's author and license in credits.json."""
import json, re, urllib.parse, urllib.request, html
UA = {"User-Agent": "community-resource-map/1.0 (github actions)"}
names = [l.strip() for l in open("resource-map/photos/wanted.txt") if l.strip()]
credits = []
for i, n in enumerate(names, 1):
    q = urllib.parse.urlencode({"action": "query", "titles": "File:" + n, "prop": "imageinfo",
        "iiprop": "url|extmetadata|size", "iiurlwidth": "1000", "format": "json"})
    try:
        r = json.load(urllib.request.urlopen(urllib.request.Request("https://commons.wikimedia.org/w/api.php?" + q, headers=UA), timeout=30))
        page = next(iter(r["query"]["pages"].values()))
        ii = page["imageinfo"][0]; md = ii.get("extmetadata", {})
        strip = lambda s: html.unescape(re.sub("<[^>]+>", "", s or "")).strip()
        url = ii.get("thumburl") or ii["url"]
        out = f"resource-map/photos/p{i}.jpg"
        open(out, "wb").write(urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60).read())
        credits.append({"file": f"p{i}.jpg", "title": n, "author": strip(md.get("Artist", {}).get("value")),
            "license": strip(md.get("LicenseShortName", {}).get("value")), "page": ii.get("descriptionurl"),
            "w": ii.get("thumbwidth") or ii.get("width"), "h": ii.get("thumbheight") or ii.get("height")})
        print("ok", n)
    except Exception as e:
        print("FAILED", n, e)
json.dump(credits, open("resource-map/photos/credits.json", "w"), indent=1)
