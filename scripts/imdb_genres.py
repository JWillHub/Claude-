"""Build compact per-kind genre catalogs from IMDb's datasets, for Lunar's Search tab.

Reads title.basics.tsv.gz and title.ratings.tsv.gz from <dataset dir> and writes
  <out>/g/movie.json   feature films with at least MOVIE_VOTES IMDb votes
  <out>/g/tv.json      series and mini-series with at least TV_VOTES IMDb votes
Each file: {"g": [genre names], "built": date, "min": votes, "r": [[id number, year, votes, rating x10, genre bits], ...]}
sorted by votes (most first). The id number is the tconst without "tt" (put back as "tt" + zero-padded to 7 digits).

Usage: python scripts/imdb_genres.py <dataset dir> <out dir>
Information courtesy of IMDb (https://www.imdb.com). Used with permission. Personal, non-commercial use.
"""
import gzip, json, os, sys, datetime

src, out = sys.argv[1], sys.argv[2]
MIN = {'movie': int(os.environ.get('MOVIE_VOTES', '1000')), 'tv': int(os.environ.get('TV_VOTES', '500'))}
NA = '\\N'
GENRES = ['Action', 'Adventure', 'Animation', 'Biography', 'Comedy', 'Crime', 'Documentary', 'Drama', 'Family', 'Fantasy',
          'Film-Noir', 'Game-Show', 'History', 'Horror', 'Music', 'Musical', 'Mystery', 'News', 'Reality-TV', 'Romance',
          'Sci-Fi', 'Sport', 'Talk-Show', 'Thriller', 'War', 'Western']
BIT = {g: 1 << i for i, g in enumerate(GENRES)}
KIND = {'movie': 'movie', 'tvSeries': 'tv', 'tvMiniSeries': 'tv'}

def rows(name):
    with gzip.open(os.path.join(src, name), 'rt', encoding='utf-8', newline='') as f:
        f.readline()
        for line in f:
            yield line.rstrip('\n').split('\t')

ratings = {}
for row in rows('title.ratings.tsv.gz'):
    try:
        v = int(row[2])
        if v >= min(MIN.values()): ratings[row[0]] = (float(row[1]), v)
    except (ValueError, IndexError):
        pass
print('ratings kept', len(ratings), flush=True)

lists = {'movie': [], 'tv': []}
for row in rows('title.basics.tsv.gz'):
    if len(row) < 9: continue
    kind = KIND.get(row[1])
    if not kind or row[4] == '1': continue                      # adult titles never
    r = ratings.get(row[0])
    if not r or r[1] < MIN[kind]: continue
    gs = [] if row[8] == NA else row[8].split(',')
    if 'Adult' in gs or 'Short' in gs: continue
    bits = 0
    for g in gs: bits |= BIT.get(g, 0)
    year = int(row[5]) if row[5].isdigit() else 0
    lists[kind].append([int(row[0][2:]), year, r[1], round(r[0] * 10), bits])

os.makedirs(os.path.join(out, 'g'), exist_ok=True)
built = datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%d')
for kind, lst in lists.items():
    lst.sort(key=lambda x: -x[2])
    with open(os.path.join(out, 'g', kind + '.json'), 'w') as f:
        json.dump({'g': GENRES, 'built': built, 'min': MIN[kind], 'r': lst}, f, separators=(',', ':'))
    print('genres', kind, len(lst), flush=True)
