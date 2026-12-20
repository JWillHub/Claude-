"""Builds the Grant Finder data file from the public Grants.gov API.

Runs in GitHub Actions (see .github/workflows/grants-data.yml) and writes:
  out/grants.json   the grants the app shows
  out/debug.json    raw samples, used only to check field names

No key is needed: Grants.gov says search2 and fetchOpportunity need no sign-in.
"""
import html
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

MAX_DETAILS = 320

# Agencies that fund community programs like peer support get a boost; research and
# unrelated agencies get pushed down. Matched against the start of the agency code.
AGENCY_WEIGHT = [
    ("HHS-SAMHS", 14), ("HHS-HRSA", 6), ("HHS-ACL", 4), ("USDOJ", 5), ("VA", 6),
    ("HHS-ACF", 4), ("HHS-CDC-NCIPC", 3), ("HHS-OPHS", 2), ("HHS-CMS", 2), ("USDA", 1),
    ("HUD", 3), ("DOL", 3), ("AC", 2), ("HHS-IHS", 0), ("HHS-CDC", 0),
    ("HHS-NIH", -10), ("NSF", -25), ("NASA", -25), ("DOS", -25), ("DOE", -25),
    ("DOI", -25), ("EPA", -25), ("DOC-NOAA", -25), ("DOT", -20), ("NEA", -20), ("NEH", -20), ("DOD", -15), ("DOC", -15), ("MCC", -25), ("HHS-FDA", -15),
]
RESEARCH_WORDS = re.compile(
    r"\b(R0[0-9]|R1[0-9]|R2[0-9]|R3[0-9]|R4[0-9]|R6[0-9]|U0[0-9]|U1[0-9]|U2[0-9]|U5[0-9]|P50|K[0-9]{2}|T32|F3[0-9]|"
    r"clinical trial|research|genomic|neuroscience|biomarker|laborator|epidemiolog|mechanis|animal|"
    r"pilot and feasibility|small business innovation|SBIR|STTR)\b", re.I)
OFF_TOPIC = re.compile(r"\b(mineral|recycl|disaster|ecosystem|species|wildlife|economic recovery|energy|climate|"
                       r"fisher|forest|agricultur|aviation|semiconductor|nuclear)\w*", re.I)
# For a local community nonprofit (a community mental health center): what rules a grant out.
NOT_LOCAL_TITLE = re.compile(
    r"technical assistance|\bTA center|training and technical|\bevaluation\b|national (center|network|coordinat)|coordinating center|"
    r"invited to apply|limited competition|single source|\bHIV\b|maternal|pregnan|postpartum|dislocated worker|"
    r"\btribal\b|\bIndian\b|for states\b|state pilot|\bguam\b|campus|universit|construction|legacy grant|fishing|immuniz|"
    r"solid waste|graduate medical|independent living|health information center|competing continuation|data access|"
    r"public health infrastructure|global|international|residency|health value|assessment program|obstetric|"
    r"primary care association|state awards|appalachia|restoration|landscape|national rural|school lunch", re.I)
NOT_LOCAL_ELIG = re.compile(
    r"limited to (recovery community|institutions of higher|state|single state|counties|hospitals|community-based coalitions|those identified)|"
    r"statutorily limited to (states|state governments|institutions)|only state and tribal|tribe as defined|ihs contracted|"
    r"national nonprofit|political subdivisions|intended for states|consumer-controlled|primary care residency|"
    r"invitation to apply|limited to states|eligibility is limited to states", re.I)
OPEN_ELIG = re.compile(r"non-?profit|community-based|any domestic|public (and|or) private|faith-based|full and open", re.I)
NONPROFIT_TYPES = ("Nonprofits having a 501(c)(3)", "Nonprofits that do not have", "Unrestricted")


def agency_weight(code):
    for prefix, w in AGENCY_WEIGHT:
        if (code or "").startswith(prefix):
            return w
    return 0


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
    text = html.unescape(text).replace("\xa0", " ")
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
    t = re.sub(r"peer[- ]review\w*", "", text.lower())
    hits, total = [], 0
    for word, w in TOPICS.items():
        if word in t:
            hits.append(word)
            total += w
    return total, hits


def main(out_dir):
    hits = {}
    debug = {"search_sample": None, "detail_sample": None}
    searches = [(kw, {"keyword": kw}) for kw in KEYWORDS]
    searches.append(("all SAMHSA", {"agencies": "HHS-SAMHS"}))
    for kw, body in searches:
        res = post("search2", dict(body, oppStatuses="forecasted|posted", rows=100))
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
    def pre(h):
        return len(h["_keywords"]) * 2 + score(h.get("title", ""))[0] + agency_weight(h.get("agencyCode"))
    ranked = sorted(hits.values(), key=lambda h: -pre(h))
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
        title_sc, _ = score(title)
        code = h.get("agencyCode") or ""
        research = code.startswith("HHS-NIH") or bool(RESEARCH_WORDS.search(title))
        fit = sc + title_sc + 2 * len(h["_keywords"]) + agency_weight(code) - (12 if research else 0) - (20 if OFF_TOPIC.search(title) else 0)
        if (h.get("oppStatus") or "").lower() == "posted":
            fit += 6  # open now beats coming soon
        close = to_iso(h.get("closeDate")) or to_iso(src.get("responseDate")) or to_iso(fc.get("estApplicationResponseDate"))
        grants.append({
            "id": str(h["id"]),
            "number": h.get("number") or d.get("opportunityNumber") or "",
            "title": title,
            "agency": re.sub(r"\bAdminis$", "Administration", clean(src.get("agencyName") or h.get("agency") or "")),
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
            "fit": fit,
            "research": research,
            "nonprofitOK": any(t.startswith(NONPROFIT_TYPES) for t in elig_types),
            "estimated": not syn and bool(fc),
            "ruralOnly": bool(re.search(r"\brural (counties|census tracts|areas? only|communities)\b|only support hrsa-designated rural", elig_text, re.I)),
            "hasDetail": bool(detail),
        })

    # Drop ones that match nothing about the topic at all.
    for g in grants:
        types_ok = g["nonprofitOK"] or (any(t.startswith("Others") for t in g["eligibleTypes"]) and OPEN_ELIG.search(g["eligibilityText"]))
        reason = ""
        if g["research"]:
            reason = "Research grant"
        elif NOT_LOCAL_ELIG.search(g["eligibilityText"]):
            reason = "Limited to certain applicants (see who can apply)"
        elif NOT_LOCAL_TITLE.search(g["title"]):
            reason = "National, technical assistance, or a different focus"
        elif g["eligibleTypes"] and not types_ok:
            reason = "Nonprofits can't apply"
        g["fitsLocal"] = not reason
        g["hiddenWhy"] = reason
    today = datetime.now(timezone.utc).strftime("%Y-%m-%d")
    # Drop posted grants whose deadline already passed, and ones that match nothing about the topic.
    grants = [g for g in grants
              if g["fit"] >= 8 and g["topics"]
              and not (g["status"] == "posted" and g["closeDate"] and g["closeDate"] < today)]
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
