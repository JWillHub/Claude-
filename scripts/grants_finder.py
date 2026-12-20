"""Builds the Grant Finder data file from the public Grants.gov API.

Runs in GitHub Actions (see .github/workflows/grants-data.yml) and writes:
  out/grants.json   the grants the app shows
  out/debug.json    raw samples, used only to check field names

No key is needed: Grants.gov says search2 and fetchOpportunity need no sign-in.
"""
import json
import re
import sys
import time
import urllib.request
from datetime import datetime, timezone

API = "https://api.grants.gov/v1/api"

# What to search for. Each term is one search2 call (posted + forecasted only).
KEYWORDS = [
    "peer support", "peer recovery", "peer specialist", "recovery support",
    "mental health", "behavioral health", "substance use", "opioid",
    "suicide prevention", "crisis", "co-occurring", "harm reduction",
    "recovery community", "serious mental illness", "reentry",
    "homeless mental", "veteran mental health", "rural behavioral health",
    "SAMHSA", "addiction",
]

# Words that count toward the "fits peer support" score, with weights.
TOPICS = {
    "peer": 6, "lived experience": 6, "recovery": 4, "mental health": 4,
    "behavioral health": 4, "substance use": 4, "opioid": 3, "addiction": 3,
    "suicide": 3, "crisis": 3, "co-occurring": 3, "harm reduction": 3,
    "serious mental illness": 3, "reentry": 2, "justice": 1, "homeless": 2,
    "veteran": 2, "rural": 1, "community-based": 1, "workforce": 1,
    "kansas": 4, "missouri": 2,
}

MAX_DETAILS = 220


def post(path, body, tries=3):
    data = json.dumps(body).encode()
    for attempt in range(tries):
        try:
            req = urllib.request.Request(
                f"{API}/{path}", data=data,
                headers={"Content-Type": "application/json", "User-Agent": "grant-finder-data/1.0"},
            )
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.loads(r.read().decode("utf-8", "replace"))
        except Exception as e:  # noqa: BLE001
            if attempt == tries - 1:
                print(f"  failed {path}: {e}", file=sys.stderr)
                return None
            time.sleep(2 + attempt * 3)


def clean(text):
    if not text:
        return ""
    text = re.sub(r"<br\s*/?>|</p>|</li>", "\n", str(text), flags=re.I)
    text = re.sub(r"<[^>]+>", "", text)
    text = (text.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", '"')
            .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">"))
    text = re.sub(r"[ \t]+", " ", text)
    text = re.sub(r"\n\s*\n+", "\n\n", text)
    return text.strip()


def to_iso(d):
    """Grants.gov dates come as MM/DD/YYYY or 'Mon DD, YYYY ...'. Return YYYY-MM-DD or ''."""
    if not d:
        return ""
    d = str(d).strip()
    for fmt in ("%m/%d/%Y", "%b %d, %Y %I:%M:%S %p %Z", "%b %d, %Y %I:%M:%S %p EST",
                "%b %d, %Y %I:%M:%S %p EDT", "%b %d, %Y", "%Y-%m-%d"):
        try:
            return datetime.strptime(d, fmt).strftime("%Y-%m-%d")
        except ValueError:
            pass
    m = re.match(r"([A-Z][a-z]{2}) (\d{1,2}), (\d{4})", d)
    if m:
        try:
            return datetime.strptime(" ".join(m.groups()), "%b %d %Y").strftime("%Y-%m-%d")
        except ValueError:
            pass
    m = re.match(r"(\d{4})-(\d{2})-(\d{2})", d)
    if m:
        return m.group(0)
    return ""


def money(v):
    try:
        n = float(str(v).replace(",", "").replace("$", ""))
        return int(n) if n > 0 else None
    except (TypeError, ValueError):
        return None


def score(text):
    t = text.lower()
    hits, total = [], 0
    for word, w in TOPICS.items():
        if word in t:
            hits.append(word)
            total += w
    return total, hits


def main(out_dir):
    hits = {}
    debug = {"search_sample": None, "detail_sample": None}
    for kw in KEYWORDS:
        res = post("search2", {"keyword": kw, "oppStatuses": "forecasted|posted", "rows": 100})
        if not res:
            continue
        if debug["search_sample"] is None:
            debug["search_sample"] = res
        data = res.get("data") or {}
        for h in data.get("oppHits") or []:
            hid = str(h.get("id"))
            if hid and hid not in hits:
                hits[hid] = dict(h, _keywords=[kw])
            elif hid:
                hits[hid]["_keywords"].append(kw)
        print(f"{kw}: {len(data.get('oppHits') or [])} (total {data.get('hitCount')})")
        time.sleep(0.5)

    # Rank by how many searches found it, then by topic words in the title.
    ranked = sorted(hits.values(), key=lambda h: (-len(h["_keywords"]), -score(h.get("title", ""))[0]))
    grants = []
    for i, h in enumerate(ranked):
        detail = None
        if i < MAX_DETAILS:
            detail = post("fetchOpportunity", {"opportunityId": int(h["id"])})
            time.sleep(0.3)
        d = (detail or {}).get("data") or {}
        if detail and debug["detail_sample"] is None:
            debug["detail_sample"] = detail
        syn = d.get("synopsis") or {}
        fc = d.get("forecast") or {}
        src = syn or fc
        desc = clean(src.get("synopsisDesc") or src.get("forecastDesc") or "")
        elig_types = [a.get("description", "") for a in (src.get("applicantTypes") or []) if a.get("description")]
        elig_text = clean(src.get("applicantEligibilityDesc") or "")
        title = clean(h.get("title") or d.get("opportunityTitle") or "")
        sc, topic_hits = score(" ".join([title, desc, elig_text]))
        close = to_iso(h.get("closeDate")) or to_iso(src.get("responseDate")) or to_iso(fc.get("estApplicationResponseDate"))
        grants.append({
            "id": str(h["id"]),
            "number": h.get("number") or d.get("opportunityNumber") or "",
            "title": title,
            "agency": h.get("agency") or h.get("agencyName") or src.get("agencyName") or "",
            "agencyCode": h.get("agencyCode") or "",
            "status": (h.get("oppStatus") or "").lower(),
            "openDate": to_iso(h.get("openDate")) or to_iso(src.get("postingDate")),
            "closeDate": close,
            "closeNote": clean(src.get("responseDateDesc") or fc.get("estApplicationResponseDateDesc") or ""),
            "aln": h.get("alnist") or h.get("cfdaList") or [],
            "awardCeiling": money(src.get("awardCeiling")),
            "awardFloor": money(src.get("awardFloor")),
            "totalFunding": money(src.get("estimatedFunding")),
            "awards": money(src.get("numberOfAwards") or src.get("expectedNumberOfAwards")),
            "costSharing": src.get("costSharing"),
            "eligibleTypes": elig_types,
            "eligibilityText": elig_text[:1500],
            "summary": desc[:2500],
            "contactEmail": src.get("agencyContactEmail") or "",
            "contactName": clean(src.get("agencyContactName") or ""),
            "link": f"https://www.grants.gov/search-results-detail/{h['id']}",
            "foundBy": h["_keywords"],
            "topics": topic_hits,
            "fit": sc + 2 * len(h["_keywords"]),
            "hasDetail": bool(detail),
        })

    # Drop ones that match nothing about the topic at all.
    grants = [g for g in grants if g["fit"] >= 6]
    grants.sort(key=lambda g: -g["fit"])
    out = {
        "updated": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "source": "Grants.gov public API (search2 + fetchOpportunity), posted and forecasted opportunities",
        "keywords": KEYWORDS,
        "count": len(grants),
        "grants": grants,
    }
    with open(f"{out_dir}/grants.json", "w") as f:
        json.dump(out, f, separators=(",", ":"))
    with open(f"{out_dir}/debug.json", "w") as f:
        json.dump(debug, f, indent=1)
    print(f"wrote {len(grants)} grants")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "out")
