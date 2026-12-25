package com.chery.eq7launcher.nav

import kotlin.math.*

/** منطق الملاحة الصرف (بلا أندرويد). */
data class LatLon(val lat: Double, val lon: Double)

/** type يتبع ترقيم مناورات Valhalla. */
data class Maneuver(val type: Int, val street: String, val begin: Int, val exit: Int = 0)

class Route(val points: List<LatLon>, val maneuvers: List<Maneuver>, val distanceM: Double, val durationS: Double) {
    /** المسافة التراكمية على الخط حتى كل نقطة. */
    val along = DoubleArray(points.size).also { a ->
        for (i in 1 until points.size) a[i] = a[i - 1] + meters(points[i - 1], points[i])
    }
    val length: Double get() = if (along.isEmpty()) 0.0 else along.last()
}

/** segment: قطعة الخط الأقرب، off: البعد عنها، along: المسافة المقطوعة على المسار. */
data class Match(val segment: Int, val off: Double, val along: Double)

private const val EARTH = 6371000.0

fun meters(a: LatLon, b: LatLon): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
    return 2 * EARTH * asin(min(1.0, sqrt(h)))
}

private fun matchSegment(r: Route, p: LatLon, i: Int): Match {
    val a = r.points[i]
    val b = r.points[i + 1]
    val k = cos(Math.toRadians(a.lat))
    val bx = (b.lon - a.lon) * k
    val by = b.lat - a.lat
    val px = (p.lon - a.lon) * k
    val py = p.lat - a.lat
    val len = bx * bx + by * by
    val t = if (len == 0.0) 0.0 else ((px * bx + py * by) / len).coerceIn(0.0, 1.0)
    val q = LatLon(a.lat + t * by, a.lon + t * (b.lon - a.lon))
    return Match(i, meters(p, q), r.along[i] + t * (r.along[i + 1] - r.along[i]))
}

/** يبحث أولاً قرب آخر موضع حتى لا يقفز إلى جزء لاحق يمر بنفس المكان، ثم في المسار كله. */
fun matchRoute(r: Route, p: LatLon, from: Int): Match {
    val last = r.points.size - 2
    if (last < 0) return Match(0, r.points.firstOrNull()?.let { meters(p, it) } ?: 0.0, 0.0)
    fun best(range: IntRange): Match {
        var m = matchSegment(r, p, range.first)
        for (i in range) matchSegment(r, p, i).let { if (it.off < m.off) m = it }
        return m
    }
    val start = from.coerceIn(0, last)
    val near = best(maxOf(0, start - 2)..minOf(last, start + 40))
    return if (near.off <= 40) near else best(0..last)
}

/** المناورة القادمة بعد موضع السيارة، مع المسافة إليها بالأمتار. */
fun nextManeuver(r: Route, m: Match): Pair<Int, Double>? {
    val i = r.maneuvers.indexOfFirst { it.begin > m.segment }
    if (i < 0) return null
    return i to (r.along[r.maneuvers[i].begin.coerceAtMost(r.points.size - 1)] - m.along).coerceAtLeast(0.0)
}

/** فك ترميز خط المسار بدقة 6 خانات (Valhalla) أو 5. */
fun decodePolyline(s: String, precision: Double = 1e6): List<LatLon> {
    val out = ArrayList<LatLon>()
    var i = 0
    var lat = 0L
    var lon = 0L
    fun next(): Long {
        var shift = 0
        var result = 0L
        do {
            val b = s[i++].code - 63
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
        } while (b >= 0x20)
        return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
    }
    while (i < s.length) {
        lat += next()
        lon += next()
        out.add(LatLon(lat / precision, lon / precision))
    }
    return out
}

fun arrow(type: Int): String = when (type) {
    4, 5, 6 -> "⚑"
    9, 18, 20, 23, 37 -> "↗"
    10, 11 -> "➡"
    12, 13 -> "↶"
    14, 15 -> "⬅"
    16, 19, 21, 24, 38 -> "↖"
    26, 27 -> "⟳"
    else -> "⬆"
}

private val AR_EXITS = listOf("الأول", "الثاني", "الثالث", "الرابع", "الخامس", "السادس", "السابع", "الثامن")

fun instruction(m: Maneuver, en: Boolean): String {
    val exit = m.exit
    val text = when (m.type) {
        1, 2, 3 -> if (en) "Head out" else "انطلق"
        4 -> if (en) "You have arrived" else "وصلت إلى وجهتك"
        5 -> if (en) "Your destination is on the right" else "وجهتك على اليمين"
        6 -> if (en) "Your destination is on the left" else "وجهتك على اليسار"
        9 -> if (en) "Bear right" else "انحرف يميناً قليلاً"
        10 -> if (en) "Turn right" else "انعطف يميناً"
        11 -> if (en) "Sharp right" else "انعطف يميناً بحدة"
        12, 13 -> if (en) "Make a U-turn" else "استدر للخلف"
        14 -> if (en) "Sharp left" else "انعطف يساراً بحدة"
        15 -> if (en) "Turn left" else "انعطف يساراً"
        16 -> if (en) "Bear left" else "انحرف يساراً قليلاً"
        17 -> if (en) "Take the ramp" else "اسلك المنحدر"
        18 -> if (en) "Take the ramp on the right" else "اسلك المنحدر الأيمن"
        19 -> if (en) "Take the ramp on the left" else "اسلك المنحدر الأيسر"
        20 -> if (en) "Take the exit on the right" else "اخرج من المخرج الأيمن"
        21 -> if (en) "Take the exit on the left" else "اخرج من المخرج الأيسر"
        23 -> if (en) "Keep right" else "الزم اليمين"
        24 -> if (en) "Keep left" else "الزم اليسار"
        25, 37, 38 -> if (en) "Merge" else "اندمج مع الطريق"
        26 -> when {
            exit <= 0 -> if (en) "Enter the roundabout" else "ادخل الدوار"
            en -> "At the roundabout take exit $exit"
            else -> "عند الدوار اسلك المخرج ${AR_EXITS.getOrNull(exit - 1) ?: exit}"
        }
        27 -> if (en) "Exit the roundabout" else "اخرج من الدوار"
        28 -> if (en) "Board the ferry" else "اصعد إلى العبّارة"
        else -> if (en) "Continue" else "استمر"
    }
    return if (m.street.isEmpty() || m.type in 4..6) text else "$text ${if (en) "onto" else "إلى"} ${m.street}"
}

fun distanceText(m: Double, en: Boolean): String = when {
    m >= 10000 -> "${(m / 1000).roundToInt()} ${if (en) "km" else "كم"}"
    m >= 1000 -> "${(m / 100).roundToInt() / 10.0} ${if (en) "km" else "كم"}"
    else -> "${maxOf(10, (m / 10).roundToInt() * 10)} ${if (en) "m" else "متر"}"
}

fun durationText(s: Double, en: Boolean): String {
    val min = maxOf(1, (s / 60).roundToInt())
    val h = min / 60
    return when {
        h == 0 -> "$min ${if (en) "min" else "دقيقة"}"
        else -> "$h ${if (en) "h" else "ساعة"} ${min % 60} ${if (en) "min" else "دقيقة"}"
    }
}
