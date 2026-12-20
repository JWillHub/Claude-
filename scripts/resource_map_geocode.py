"""Adds map coordinates for any address in resource-map/listings.json that
resource-map/coords.json doesn't have yet. Runs in GitHub Actions."""
import json, re, time, urllib.parse, urllib.request
LP, CP = "resource-map/listings.json", "resource-map/coords.json"
listings = json.load(open(LP))["listings"]
try: coords = json.load(open(CP))
except Exception: coords = {}
def clean(a): return re.sub(r",?\s*(Suite|Ste\.?|Unit|#)\s*[\w-]+", "", a, flags=re.I)
def census(a):
    q = urllib.parse.urlencode({"address": clean(a), "benchmark": "Public_AR_Current", "format": "json"})
    r = json.load(urllib.request.urlopen("https://geocoding.geo.census.gov/geocoder/locations/onelineaddress?" + q, timeout=30))
    m = r["result"]["addressMatches"]
    return [round(m[0]["coordinates"]["y"], 6), round(m[0]["coordinates"]["x"], 6)] if m else None
def osm(a):
    q = urllib.parse.urlencode({"q": clean(a), "format": "json", "limit": 1, "countrycodes": "us"})
    req = urllib.request.Request("https://nominatim.openstreetmap.org/search?" + q, headers={"User-Agent": "community-resource-map/1.0 (github actions)"})
    r = json.load(urllib.request.urlopen(req, timeout=30)); time.sleep(1.2)
    return [round(float(r[0]["lat"]), 6), round(float(r[0]["lon"]), 6)] if r else None
want = sorted({x.get("mapAddress") or x["address"] for x in listings if x.get("address")})
for a in want:
    if a in coords: continue
    c = None
    for f in (census, osm):
        try: c = f(a)
        except Exception as e: print("error", f.__name__, a, e)
        if c: break
    print(a, "->", c)
    if c: coords[a] = c
coords = {k: v for k, v in coords.items() if k in want}
json.dump(coords, open(CP, "w"), indent=1, sort_keys=True)
