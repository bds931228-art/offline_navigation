package com.chery.eq7launcher.nav

import android.database.sqlite.SQLiteDatabase
import kotlin.math.cos

class Place(val name: String, val area: String, val kind: String, val pos: LatLon)

object PlaceSearch {
    /** بحث في قاعدة الحزمة، الأقرب والأهم أولاً. يُستدعى خارج خيط الواجهة. */
    fun search(pack: Pack, query: String, kind: String?, near: LatLon): List<Place> {
        val words = normalizeSearch(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty() && kind == null) return emptyList()
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        words.forEach { where.add("norm LIKE ?"); args.add("%$it%") }
        if (kind != null) { where.add("kind = ?"); args.add(kind) }
        val k = cos(Math.toRadians(near.lat))
        // المدن تتقدم عند البحث بالاسم، ثم المسافة
        val order = "(CASE WHEN kind = 'place' AND rank <= 1 THEN 0 ELSE 1 END), " +
            "((lat - ${near.lat}) * (lat - ${near.lat}) + (lon - ${near.lon}) * (lon - ${near.lon}) * ${k * k})"
        return SQLiteDatabase.openDatabase(pack.search.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
            db.rawQuery("SELECT name, area, kind, lat, lon FROM place WHERE ${where.joinToString(" AND ")} ORDER BY $order LIMIT 40", args.toTypedArray()).use { q ->
                buildList {
                    while (q.moveToNext()) add(Place(q.getString(0), q.getString(1), q.getString(2), LatLon(q.getDouble(3), q.getDouble(4))))
                }
            }
        }
    }
}
