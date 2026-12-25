package com.chery.eq7launcher.ui.components

import android.annotation.SuppressLint
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chery.eq7launcher.nav.*
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import java.util.Locale

private val MOSUL = LatLng(36.34, 43.13)
private const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

private fun lineJson(r: Route?): String = if (r == null) EMPTY else
    """{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[${r.points.joinToString(",") { "[${it.lon},${it.lat}]" }}]}}"""

private fun pointJson(p: Place?): String = if (p == null) EMPTY else
    String.format(Locale.US, """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[%f,%f]}}""", p.pos.lon, p.pos.lat)

/** يتيح للشاشة طلب إعادة التمركز. */
class MapControl {
    var recenter by mutableStateOf(0)
}

/** خريطة واحدة تُستخدم في الرئيسية وشاشة الملاحة: محلية إن وُجدت الحزمة، وإلا عبر الإنترنت. */
@SuppressLint("MissingPermission")
@Composable
fun NavMap(light: Boolean, control: MapControl, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val view = remember {
        MapLibre.getInstance(context)
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true).translucentTextureSurface(true)).apply {
            onCreate(null)
            getMapAsync {
                it.uiSettings.isLogoEnabled = false
                it.uiSettings.isAttributionEnabled = false
                it.setMinZoomPreference(5.0)
                val start = Nav.here?.let { p -> LatLng(p.lat, p.lon) } ?: MOSUL
                it.cameraPosition = CameraPosition.Builder().target(start).zoom(13.0).build()
                it.addOnMapLongClickListener { to ->
                    if (!Nav.guiding) Nav.preview(Place(if (Nav.english) "Map point" else "نقطة على الخريطة", "", "point", LatLon(to.latitude, to.longitude)))
                    true
                }
                map = it
            }
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            view.onPause(); view.onStop(); view.onDestroy()
        }
    }

    val pack = MapPack.installed
    val english = Nav.english
    LaunchedEffect(map, light, pack, english) {
        style = null
        val builder = if (pack != null) Style.Builder().fromJson(offlineStyle(pack, light, english))
        else Style.Builder().fromUri("https://tiles.openfreemap.org/styles/" + if (light) "positron" else "dark")
        map?.setStyle(builder) { st ->
            st.addSource(GeoJsonSource("route", EMPTY))
            st.addSource(GeoJsonSource("dest", EMPTY))
            st.addLayer(LineLayer("route-line", "route").withProperties(
                PropertyFactory.lineColor("#22c3ff"), PropertyFactory.lineWidth(8f),
                PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round")))
            st.addLayer(CircleLayer("dest-dot", "dest").withProperties(
                PropertyFactory.circleColor("#ef5a4c"), PropertyFactory.circleRadius(10f),
                PropertyFactory.circleStrokeColor("#ffffff"), PropertyFactory.circleStrokeWidth(3f)))
            style = st
        }
    }

    val route = Nav.route
    val dest = Nav.destination
    val position = Nav.position
    val guiding = Nav.guiding
    LaunchedEffect(style, route) { style?.getSourceAs<GeoJsonSource>("route")?.setGeoJson(lineJson(route)) }
    LaunchedEffect(style, dest) { style?.getSourceAs<GeoJsonSource>("dest")?.setGeoJson(pointJson(dest)) }

    LaunchedEffect(style, position != null) {
        val m = map ?: return@LaunchedEffect
        val st = style ?: return@LaunchedEffect
        val l = position ?: return@LaunchedEffect
        m.locationComponent.apply {
            activateLocationComponent(LocationComponentActivationOptions.builder(context, st).useDefaultLocationEngine(false).build())
            isLocationComponentEnabled = true
            renderMode = RenderMode.GPS
            forceLocationUpdate(l)
        }
    }
    LaunchedEffect(position, style) {
        val c = map?.locationComponent ?: return@LaunchedEffect
        val l = position ?: return@LaunchedEffect
        if (style != null && c.isLocationComponentActivated) c.forceLocationUpdate(l)
    }
    // تتبع السيارة: أثناء الإرشاد مائل وقريب، وعند المعاينة يظهر المسار كاملاً
    LaunchedEffect(style, position != null, guiding, route, dest, control.recenter) {
        val m = map ?: return@LaunchedEffect
        if (style == null) return@LaunchedEffect
        val c = m.locationComponent
        val preview = route != null && !guiding
        if (preview && route != null && route.points.size > 1) {
            if (c.isLocationComponentActivated) c.cameraMode = CameraMode.NONE
            val bounds = LatLngBounds.Builder().apply { route.points.forEach { include(LatLng(it.lat, it.lon)) } }.build()
            val side = view.width / 6
            m.easeCamera(CameraUpdateFactory.newLatLngBounds(bounds, side * 2, view.height / 6, side, view.height / 5), 600)
        } else if (dest != null && route == null) {
            if (c.isLocationComponentActivated) c.cameraMode = CameraMode.NONE
            m.easeCamera(CameraUpdateFactory.newLatLngZoom(LatLng(dest.pos.lat, dest.pos.lon), 15.0), 600)
        } else if (c.isLocationComponentActivated) {
            c.cameraMode = CameraMode.TRACKING_GPS
            c.zoomWhileTracking(if (guiding) 16.5 else 15.5)
            c.tiltWhileTracking(if (guiding) 50.0 else 0.0)
        }
    }
    AndroidView({ view }, modifier)
}
