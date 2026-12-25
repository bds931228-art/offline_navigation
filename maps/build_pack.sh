#!/usr/bin/env bash
# يبني حزمة خرائط العراق: خريطة + شبكة توجيه + بحث. يتطلب Java 21 و: pip install -r maps/requirements.txt
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="${1:-$PWD/maps-out}"
PBF_URL="${PBF_URL:-https://download.geofabrik.de/asia/iraq-latest.osm.pbf}"
VERSION="$(date -u +%Y%m%d)"
mkdir -p "$OUT/work/pack"
cd "$OUT/work"

[ -f iraq.osm.pbf ] || curl -fL --retry 5 -o iraq.osm.pbf "$PBF_URL"

# 1) خريطة العرض (مخطط OpenMapTiles)
[ -f planetiler.jar ] || curl -fL --retry 5 -o planetiler.jar \
  https://github.com/onthegomap/planetiler/releases/latest/download/planetiler.jar
java -Xmx5g -jar planetiler.jar --osm-path=iraq.osm.pbf --download --languages=ar,en,ku \
  --output=pack/map.mbtiles --force

# 2) شبكة التوجيه (Valhalla)
valhalla_build_config --mjolnir-tile-dir "$PWD/tiles" --mjolnir-tile-extract "$PWD/pack/routing.tar" \
  --mjolnir-admin "$PWD/admins.sqlite" --mjolnir-timezone "" > valhalla.json
rm -rf tiles
valhalla_build_admins -c valhalla.json iraq.osm.pbf
valhalla_build_tiles -c valhalla.json iraq.osm.pbf
valhalla_build_extract -c valhalla.json --overwrite

# 3) البحث
python3 "$HERE/build_search.py" iraq.osm.pbf pack/search.db

# 4) التغليف
python3 "$HERE/package.py" pack "$OUT" "$VERSION"
