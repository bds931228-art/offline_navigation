package com.chery.eq7launcher.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chery.eq7launcher.model.LauncherState
import com.chery.eq7launcher.nav.*
import com.chery.eq7launcher.ui.components.MapControl
import com.chery.eq7launcher.ui.components.NavMap
import com.chery.eq7launcher.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val PANEL = Color(0xF2142029)
private val LINE = Color(0x405DDCEB)

private val CATEGORIES = listOf(
    "charging" to ("⚡ شحن" to "⚡ Charge"),
    "fuel" to ("⛽ وقود" to "⛽ Fuel"),
    "hospital" to ("✚ مستشفى" to "✚ Hospital"),
    "food" to ("🍽 مطاعم" to "🍽 Food"),
    "parking" to ("🅿 مواقف" to "🅿 Parking")
)

/** أزرار كبيرة تناسب اللمس أثناء القيادة. */
@Composable
private fun Key(label: String, modifier: Modifier = Modifier, fill: Color = Color(0xFF232F3A), color: Color = TextPrimary, onClick: () -> Unit) {
    Box(modifier.height(62.dp).glass(14, fill, LINE).tap(onClick).padding(horizontal = 16.dp), Alignment.Center) {
        T(label, 21, color = color, bold = true)
    }
}

@Composable
fun NavigationScreen(state: LauncherState, onBack: () -> Unit) {
    val control = remember { MapControl() }
    var data by remember { mutableStateOf(MapPack.installed == null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Nav.startLocation() }
    LaunchedEffect(Unit) {
        if (!Nav.startLocation()) ask.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF101A23))) {
        NavMap(false, control, Modifier.fillMaxSize())

        if (Nav.guiding) Guidance(state) else Box(Modifier.at(24, 24, 540, 708)) {
            val dest = Nav.destination
            if (dest == null) SearchPanel() else RouteCard(dest)
        }

        Column(Modifier.at(1900, 24, 92, 500), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Key("✕", Modifier.fillMaxWidth(), onClick = onBack)
            Key("◎", Modifier.fillMaxWidth(), color = AlertAmber) { control.recenter++ }
            Key(if (Nav.muted) "🔇" else "🔊", Modifier.fillMaxWidth()) { Nav.toggleMute() }
            Key("🗺", Modifier.fillMaxWidth(), color = if (MapPack.update != null) AlertAmber else TextPrimary) { data = true }
        }
        Nav.message?.let {
            Box(Modifier.at(640, 24, 740, 56).glass(14, PANEL, LINE).tap { Nav.message = null }, Alignment.Center) { T(it, 19) }
        }
        T("© OpenMapTiles © OpenStreetMap", 13, Modifier.at(1720, 730, 280, 20), TextSecondary)
        if (data) Box(Modifier.at(588, 90, 840, 560)) { MapDataPanel { data = false } }
    }
}

@Composable
private fun SearchPanel() {
    var query by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    val focus = LocalFocusManager.current
    val pack = MapPack.installed
    LaunchedEffect(query, kind, pack) {
        delay(250)
        results = if (pack == null) emptyList() else withContext(Dispatchers.IO) {
            val near = Nav.here ?: LatLon(36.34, 43.13)
            runCatching { PlaceSearch.search(pack, query, kind, near) }.getOrDefault(emptyList())
        }
    }
    Column(Modifier.fillMaxSize().glass(18, PANEL, LINE).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = TextStyle(color = TextPrimary, fontSize = 24.sp, textAlign = TextAlign.Right, textDirection = TextDirection.Content),
            cursorBrush = SolidColor(TextPrimary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().height(62.dp).glass(12, Color(0xFF0D151C), LINE).padding(horizontal = 16.dp), Alignment.CenterEnd) {
                    if (query.isEmpty()) T(tr("ابحث عن مدينة أو شارع أو مكان", "Search city, street or place"), 20, color = TextSecondary)
                    inner()
                }
            }
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            CATEGORIES.take(3).forEach { (k, l) ->
                Key(tr(l.first, l.second), Modifier.weight(1f), if (kind == k) Color(0xFF1D5566) else Color(0xFF232F3A)) { kind = if (kind == k) null else k }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            CATEGORIES.drop(3).forEach { (k, l) ->
                Key(tr(l.first, l.second), Modifier.weight(1f), if (kind == k) Color(0xFF1D5566) else Color(0xFF232F3A)) { kind = if (kind == k) null else k }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            val missing = tr("لم يُحفظ بعد: اختر مكاناً ثم احفظه", "Not set: pick a place, then save it")
            Key(tr("⌂ البيت", "⌂ Home"), Modifier.weight(1f)) { Nav.saved("home")?.let { Nav.preview(it) } ?: run { Nav.message = missing } }
            Key(tr("▣ العمل", "▣ Work"), Modifier.weight(1f)) { Nav.saved("work")?.let { Nav.preview(it) } ?: run { Nav.message = missing } }
        }
        if (pack == null) T(tr("البحث يحتاج خرائط العراق (زر 🗺). ويمكنك الضغط مطولاً على الخريطة", "Search needs the Iraq maps (🗺). Or long-press the map"), 17, color = TextSecondary, lines = 3)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results) { p ->
                Column(
                    Modifier.fillMaxWidth().glass(12, Color(0xFF1B2833), Color.Transparent).tap { focus.clearFocus(); Nav.preview(p) }.padding(12.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    T(p.name, 21, bold = true)
                    val away = Nav.here?.let { distanceText(meters(it, p.pos), Nav.english) }.orEmpty()
                    T(listOf(p.area, away).filter { it.isNotEmpty() }.joinToString("  •  "), 16, color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun RouteCard(dest: Place) {
    Column(
        Modifier.fillMaxWidth().glass(18, PANEL, LINE).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        T(dest.name, 28, bold = true, lines = 2)
        if (dest.area.isNotEmpty()) T(dest.area, 18, color = TextSecondary)
        val r = Nav.route
        when {
            Nav.calculating -> T(tr("جارٍ حساب المسار…", "Routing…"), 22)
            r != null -> {
                T("${durationText(r.durationS, Nav.english)}  •  ${distanceText(r.distanceM, Nav.english)}", 30, color = AlertAmber, bold = true)
                Key(tr("▶ ابدأ الملاحة", "▶ Start"), Modifier.fillMaxWidth(), Color(0xFF12705A)) { Nav.startGuidance() }
            }
            else -> Key(tr("إعادة المحاولة", "Retry"), Modifier.fillMaxWidth()) { Nav.retry() }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            val done = tr("تم الحفظ", "Saved")
            Key(tr("حفظ كالبيت", "Save as home"), Modifier.weight(1f)) { Nav.save("home", dest); Nav.message = done }
            Key(tr("حفظ كالعمل", "Save as work"), Modifier.weight(1f)) { Nav.save("work", dest); Nav.message = done }
        }
        Key(tr("إلغاء", "Cancel"), Modifier.fillMaxWidth(), color = AlertRed) { Nav.stop() }
    }
}

@Composable
private fun BoxScope.Guidance(state: LauncherState) {
    val n = Nav.next
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Row(Modifier.at(24, 24, 580, 150).glass(18, PANEL, LINE).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            T(n?.let { distanceText(it.second, Nav.english) } ?: "…", 40, color = AlertAmber, bold = true)
            T(n?.let { instruction(it.first, Nav.english) } ?: tr("اتبع المسار", "Follow the route"), 22, lines = 2)
        }
        Spacer(Modifier.width(20.dp))
        T(n?.let { arrow(it.first.type) } ?: "⬆", 70, bold = true)
    }
    val speed = if (state.vehicle.speedValid) state.vehicle.speedKmh else (Nav.position?.speed ?: 0f) * 3.6f
    Row(Modifier.at(24, 640, 760, 92).glass(18, PANEL, LINE).padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Key(tr("إنهاء", "End"), Modifier.width(120.dp), color = AlertRed) { Nav.stop() }
        T("${speed.toInt()} ${tr("كم/س", "km/h")}", 30, color = if (speed > state.speedLimitKmh) AlertRed else TextPrimary, bold = true)
        T(distanceText(Nav.remainingM, Nav.english), 24, bold = true)
        T(durationText(Nav.remainingS, Nav.english), 24, color = AlertAmber, bold = true)
    }
}
