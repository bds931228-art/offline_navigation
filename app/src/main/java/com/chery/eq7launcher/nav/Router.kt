package com.chery.eq7launcher.nav

import android.content.Context
import com.valhalla.valhalla.Valhalla
import com.valhalla.valhalla.config.ValhallaConfigFactory
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.util.Locale

/** حساب المسار: داخل الجهاز بالحزمة، أو عبر الإنترنت إن لم تُثبت. تُستدعى من خيط واحد. */
object Router {
    private var engine: Valhalla? = null
    private var engineFile = ""

    private fun engine(context: Context, pack: Pack): Valhalla {
        val path = pack.routing.absolutePath
        engine?.let { if (engineFile == path) return it }
        engine?.close()
        engine = null
        return Valhalla(context.applicationContext, ValhallaConfigFactory.usingTileExtract(path)).also {
            engine = it
            engineFile = path
        }
    }

    fun route(context: Context, pack: Pack?, from: LatLon, to: LatLon, heading: Float?): Route =
        if (pack != null) offline(context, pack, from, to, heading) else online(from, to)

    private fun offline(context: Context, pack: Pack, from: LatLon, to: LatLon, heading: Float?): Route {
        val start = JSONObject().put("lat", from.lat).put("lon", from.lon)
        if (heading != null) start.put("heading", heading.toInt())
        val request = JSONObject()
            .put("locations", JSONArray().put(start).put(JSONObject().put("lat", to.lat).put("lon", to.lon)))
            .put("costing", "auto")
            .put("units", "kilometers")
        val trip = JSONObject(engine(context, pack).routeRaw(request.toString())).getJSONObject("trip")
        val leg = trip.getJSONArray("legs").getJSONObject(0)
        val list = leg.getJSONArray("maneuvers")
        val maneuvers = (0 until list.length()).map { i ->
            val m = list.getJSONObject(i)
            Maneuver(
                m.getInt("type"), m.optJSONArray("street_names")?.optString(0).orEmpty(),
                m.getInt("begin_shape_index"), m.optInt("roundabout_exit_count")
            )
        }
        val sum = trip.getJSONObject("summary")
        return Route(decodePolyline(leg.getString("shape")), maneuvers, sum.getDouble("length") * 1000, sum.getDouble("time"))
    }

    /** خادم OSRM التجريبي، كما في النسخة السابقة. */
    private fun online(from: LatLon, to: LatLon): Route {
        val url = String.format(
            Locale.US, "https://router.project-osrm.org/route/v1/driving/%f,%f;%f,%f?overview=full&geometries=polyline6&steps=true",
            from.lon, from.lat, to.lon, to.lat
        )
        val con = URL(url).openConnection().apply {
            setRequestProperty("User-Agent", "CheryEQ7Launcher")
            connectTimeout = 8000
            readTimeout = 8000
        }
        val r = JSONObject(con.getInputStream().bufferedReader().readText()).getJSONArray("routes").getJSONObject(0)
        val points = decodePolyline(r.getString("geometry"))
        val steps = r.getJSONArray("legs").getJSONObject(0).getJSONArray("steps")
        var index = 0
        val maneuvers = (0 until steps.length()).map { i ->
            val s = steps.getJSONObject(i)
            val m = s.getJSONObject("maneuver")
            val at = m.getJSONArray("location")
            val p = LatLon(at.getDouble(1), at.getDouble(0))
            // موضع المناورة على الخط، بالتقدم للأمام فقط
            var best = index
            for (j in index until points.size) {
                if (meters(points[j], p) < meters(points[best], p)) best = j
                if (meters(points[best], p) < 2) break
            }
            index = best
            Maneuver(osrmType(m.getString("type"), m.optString("modifier")), s.optString("name"), best, m.optInt("exit"))
        }
        return Route(points, maneuvers, r.getDouble("distance"), r.getDouble("duration"))
    }

    private fun osrmType(type: String, modifier: String): Int = when {
        type == "depart" -> 1
        type == "arrive" -> 4
        type == "roundabout" || type == "rotary" -> 26
        modifier == "uturn" -> 13
        modifier == "sharp right" -> 11
        modifier == "right" -> 10
        modifier == "slight right" -> 9
        modifier == "sharp left" -> 14
        modifier == "left" -> 15
        modifier == "slight left" -> 16
        else -> 8
    }
}
