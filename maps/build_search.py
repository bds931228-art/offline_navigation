#!/usr/bin/env python3
"""يبني قاعدة بحث SQLite من ملف OSM: المدن والأحياء والشوارع والأماكن المهمة."""
import sqlite3
import sys
import unicodedata

import osmium

TABLE = str.maketrans({
    "أ": "ا", "إ": "ا", "آ": "ا", "ٱ": "ا", "ة": "ه", "ى": "ي", "ئ": "ي", "ی": "ي", "ؤ": "و", "ک": "ك",
    **{c: str(i) for i, c in enumerate("٠١٢٣٤٥٦٧٨٩")},
    **{c: str(i) for i, c in enumerate("۰۱۲۳۴۵۶۷۸۹")},
})


def normalize(s):
    """يجب أن يطابق normalizeSearch() في SearchText.kt"""
    out = []
    for c in s.lower().translate(TABLE):
        if "\u064b" <= c <= "\u065f" or c in "\u0670\u0640":
            continue
        out.append(c if unicodedata.category(c)[0] == "L" or c.isdecimal() else " ")
    return " ".join("".join(out).split())


# (المفتاح، القيمة) -> (النوع، كلمات بحث إضافية، الأولوية)
KINDS = {
    ("amenity", "fuel"): ("fuel", "محطة وقود بنزين fuel", 3),
    ("amenity", "charging_station"): ("charging", "محطة شحن كهربائي شاحن charging", 2),
    ("amenity", "hospital"): ("hospital", "مستشفى hospital", 2),
    ("amenity", "clinic"): ("hospital", "عيادة مركز صحي clinic", 4),
    ("amenity", "pharmacy"): ("pharmacy", "صيدلية pharmacy", 4),
    ("amenity", "restaurant"): ("food", "مطعم restaurant", 5),
    ("amenity", "fast_food"): ("food", "مطعم وجبات سريعة", 5),
    ("amenity", "cafe"): ("food", "مقهى كافيه cafe", 5),
    ("amenity", "parking"): ("parking", "موقف سيارات كراج parking", 6),
    ("amenity", "place_of_worship"): ("mosque", "مسجد جامع كنيسة", 4),
    ("amenity", "school"): ("school", "مدرسه school", 5),
    ("amenity", "university"): ("school", "جامعه university", 2),
    ("amenity", "college"): ("school", "كليه معهد college", 4),
    ("amenity", "bank"): ("bank", "مصرف بنك bank", 5),
    ("amenity", "police"): ("police", "شرطه police", 4),
    ("shop", "mall"): ("shop", "مول مركز تسوق mall", 3),
    ("shop", "supermarket"): ("shop", "اسواق سوبرماركت supermarket", 4),
    ("shop", "car_repair"): ("repair", "تصليح سيارات ورشه", 5),
    ("tourism", "hotel"): ("hotel", "فندق hotel", 4),
    ("tourism", "attraction"): ("attraction", "معلم سياحي", 3),
    ("leisure", "park"): ("park", "حديقه متنزه park", 4),
    ("aeroway", "aerodrome"): ("airport", "مطار airport", 2),
}
PLACES = {"city": 0, "town": 1, "suburb": 3, "neighbourhood": 4, "quarter": 4, "village": 3, "hamlet": 6}
QUICK = {"fuel", "charging", "hospital", "food", "parking"}  # تظهر حتى بلا اسم


def classify(tags):
    place = tags.get("place")
    if place in PLACES:
        return "place", "", PLACES[place]
    for (k, v), info in KINDS.items():
        if tags.get(k) == v:
            return info
    if any(k in tags for k in ("shop", "amenity", "office", "tourism", "healthcare")):
        return "poi", "", 7
    return None


def main(pbf, db_path):
    items, streets, settlements = [], {}, []
    fp = osmium.FileProcessor(pbf).with_locations()
    for o in fp:
        tags = o.tags
        if len(tags) == 0:
            continue
        if o.is_node():
            lat, lon = o.location.lat, o.location.lon
        elif o.is_way():
            pts = [(n.location.lat, n.location.lon) for n in o.nodes if n.location.valid()]
            if not pts:
                continue
            if "highway" in tags:
                name = tags.get("name") or tags.get("name:ar")
                if name:
                    mid = pts[len(pts) // 2]
                    key = (name, round(mid[0] * 30), round(mid[1] * 30))  # نحو 3 كم
                    streets.setdefault(key, (name, tags.get("name:en", ""), "street", "شارع", 5, *mid))
                continue
            lat = sum(p[0] for p in pts) / len(pts)
            lon = sum(p[1] for p in pts) / len(pts)
        else:
            continue
        info = classify(tags)
        if not info:
            continue
        kind, words, rank = info
        name = tags.get("name:ar") or tags.get("name") or tags.get("name:en")
        if not name:
            if kind not in QUICK:
                continue
            name = words.rsplit(" ", 1)[0]
        others = [tags.get(k, "") for k in ("name", "name:en", "alt_name", "old_name", "brand")]
        items.append((name, tags.get("name:en", ""), kind, " ".join([words, *others]), rank, lat, lon))
        if tags.get("place") in ("city", "town", "village"):
            settlements.append((name, lat, lon))

    items.extend(streets.values())

    # أقرب مدينة أو قرية لكل نتيجة، عبر شبكة خشنة
    grid = {}
    for s in settlements:
        grid.setdefault((int(s[1] * 4), int(s[2] * 4)), []).append(s)

    def area(lat, lon):
        y, x = int(lat * 4), int(lon * 4)
        near = [s for dy in (-1, 0, 1) for dx in (-1, 0, 1) for s in grid.get((y + dy, x + dx), [])]
        if not near:
            return ""
        return min(near, key=lambda s: (s[1] - lat) ** 2 + ((s[2] - lon) * 0.8) ** 2)[0]

    db = sqlite3.connect(db_path)
    db.execute("DROP TABLE IF EXISTS place")
    db.execute("CREATE TABLE place(name TEXT, name_en TEXT, kind TEXT, norm TEXT, area TEXT, rank INTEGER, lat REAL, lon REAL)")
    db.executemany(
        "INSERT INTO place VALUES(?,?,?,?,?,?,?,?)",
        ((n, en, kind, normalize(f"{n} {extra} {area(la, lo)}"), area(la, lo), rank, la, lo)
         for n, en, kind, extra, rank, la, lo in items),
    )
    db.execute("CREATE INDEX place_kind ON place(kind)")
    db.commit()
    db.execute("VACUUM")
    db.close()
    print(f"search.db: {len(items)} نتيجة")
    return len(items)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
