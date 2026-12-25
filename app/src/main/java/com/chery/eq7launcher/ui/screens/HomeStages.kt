package com.chery.eq7launcher.ui.screens

import com.chery.eq7launcher.nav.MapPack
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chery.eq7launcher.R
import com.chery.eq7launcher.model.*
import com.chery.eq7launcher.ui.components.*
import com.chery.eq7launcher.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.cos
import kotlin.math.sin

typealias Update = (LauncherState.() -> LauncherState) -> Unit

val CITIES = listOf("الموصل" to "Mosul", "دهوك" to "Duhok", "أربيل" to "Erbil")

/** طبقة الخلفية لكل ثيم أو الخلفية المخصصة. */
@Composable
fun HomeBackground(state: LauncherState) {
    val context = LocalContext.current
    val custom by produceState<ImageBitmap?>(null, state.wallpaperUri, state.wallpaper) {
        value = if (state.wallpaper != Wallpaper.CUSTOM || state.wallpaperUri.isEmpty()) null
        else withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(state.wallpaperUri)
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                o.inSampleSize = maxOf(1, o.outWidth / 1920)
                o.inJustDecodeBounds = false
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }?.asImageBitmap()
            }.getOrNull()
        }
    }
    val res = when {
        state.wallpaper == Wallpaper.GLASSHOUSE -> R.drawable.bg_glasshouse
        state.theme == LauncherTheme.SPATIAL -> R.drawable.bg_spatial
        state.theme == LauncherTheme.DIAGONAL -> R.drawable.bg_diagonal
        state.theme == LauncherTheme.HORIZON -> R.drawable.bg_horizon
        else -> null
    }
    val bitmap = custom
    when {
        bitmap != null -> Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        res != null -> Image(painterResource(res), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        else -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0D1B27), Color(0xFF0A141E)))))
    }
}

@Composable
fun HomeStage(state: LauncherState, update: Update) {
    var cityMenu by remember { mutableStateOf(false) }
    var palette by remember { mutableStateOf(false) }

    if (state.theme == LauncherTheme.CLASSIC) ClassicStage(state, update, { cityMenu = !cityMenu }, { palette = !palette })
    else OpenStage(state, { cityMenu = !cityMenu }, { palette = !palette })

    if (cityMenu) {
        val (x, y) = if (state.theme == LauncherTheme.CLASSIC) 1150 to 165 else 1740 to 172
        Box(Modifier.fillMaxSize().tap { cityMenu = false })
        CityMenu(state, x, y) { update { copy(city = it) }; cityMenu = false }
    }
    if (palette) {
        val (x, y) = 207 to 520
        Box(Modifier.fillMaxSize().tap { palette = false })
        AccentPopup(state, x, y) { update { copy(customAccent = it) }; palette = false }
    }
}

@Composable
private fun CarImage(state: LauncherState, cx: Int, cy: Int, carWidth: Int) {
    // السيارة تشغل 1010×484 بدءاً من (139,156) داخل صورة 1280×720
    val w = carWidth * 1280 / 1010
    val h = w * 720 / 1280
    Image(
        painterResource(state.carColor.side), "Chery eQ7",
        Modifier.at(cx - w * 644 / 1280, cy - h * 398 / 720, w, h), contentScale = ContentScale.Fit
    )
}

private class Chip(val x: Int, val y: Int, val dotX: Int, val dotY: Int)

@Composable
private fun TireChips(state: LauncherState, chips: List<Chip>, light: Boolean, w: Int = 100, h: Int = 34, size: Int = 16) {
    val line = if (light) Color(0xFF9AAAC0) else state.accent.copy(alpha = 0.75f)
    Canvas(Modifier.fillMaxSize()) {
        scale(1.dp.toPx(), Offset.Zero) {
            chips.forEach { c ->
                val above = c.dotY > c.y
                val start = if (light) Offset(c.x.toFloat(), c.y + if (above) h / 2f else -h / 2f)
                else Offset(c.x + if (c.dotX > c.x) w / 2f else -w / 2f, c.y.toFloat())
                val bend = if (light) Offset(c.x.toFloat(), c.dotY + if (above) -34f else 34f)
                else Offset(start.x + if (c.dotX > c.x) 10f else -10f, start.y)
                val end = Offset(c.dotX.toFloat(), c.dotY.toFloat())
                drawLine(line, start, bend, 1.2f)
                drawLine(line, bend, end, 1.2f)
                drawCircle(line, 3.5f, end)
            }
        }
    }
    chips.forEachIndexed { i, c ->
        Row(
            Modifier.at(c.x - w / 2, c.y - h / 2, w, h).glass(
                11, if (light) Color(0xE6FFFFFF) else Color(0xB3223040),
                if (light) Color(0x2222344A) else Color(0x55A8C4D8)
            ),
            Arrangement.Center, Alignment.CenterVertically
        ) {
            val fg = if (light) Color(0xFF22344A) else TextPrimary
            T(listOf("FL", "FR", "RL", "RR")[i] + " ", size, color = fg.copy(alpha = 0.65f))
            T("${state.vehicle.tireBar[i] ?: "--"} bar", size, color = fg, bold = true)
        }
    }
}

@Composable
private fun PaletteButton(x: Int, y: Int, light: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.at(x - 33, y - 21, 66, 42)
            .glass(21, if (light) Color.White else Color(0xCC1C2A36), Color(0x55A8C4D8)).tap(onClick),
        Arrangement.Center, Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(24.dp)) {
            drawCircle(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
            drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent)))
        }
        Ic(Icons.Default.ArrowDropDown, if (light) Color(0xFF22344A) else TextPrimary, 22)
    }
}

@Composable
private fun AccentPopup(state: LauncherState, x: Int, y: Int, onPick: (Color?) -> Unit) {
    val pastel = state.theme == LauncherTheme.DIAGONAL
    val colors = if (pastel)
        listOf(state.theme.accent, Color(0xFF8CCBF0), Color(0xFFF0A58C), Color(0xFF8EDB9E), Color(0xFFC59BE8))
    else listOf(Color(0xFF5DDCEB), Color(0xFF2B7FF0), Color(0xFFFF8C1A), Color(0xFFF23A3A), Color(0xFF35C759), Color(0xFFE8B45B))
    val spectrum = listOf(Color(0xFFFF7A7A), Color(0xFFF5E663), Color(0xFF5CE68A), Color(0xFF4DD8F0), Color(0xFF5B7CFF), Color(0xFFC45BE8), Color(0xFFFF5A5A), Color(0xFF2FBF5B))
    Column(
        Modifier.offset(x.dp, y.dp).width(206.dp)
            .glass(12, if (pastel) Color.White else Color(0xF22A3844), Color(0x55A8C4D8)).tap { }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!pastel) {
            Box(
                Modifier.fillMaxWidth().height(16.dp).glass(8).background(Brush.horizontalGradient(spectrum))
                    .pointerInput(Unit) {
                        detectTapGestures { p ->
                            val f = (p.x / size.width).coerceIn(0f, 0.999f) * (spectrum.size - 1)
                            onPick(lerp(spectrum[f.toInt()], spectrum[f.toInt() + 1], f - f.toInt()))
                        }
                    }
            )
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            colors.forEach { c ->
                Box(
                    Modifier.size(24.dp)
                        .glass(12, c, if (state.accent == c) Color(0xFF7A90A8).takeIf { pastel } ?: Color.White else Color.Transparent)
                        .tap { onPick(if (c == state.theme.accent) null else c) }
                )
            }
        }
    }
}

@Composable
private fun CityMenu(state: LauncherState, x: Int, y: Int, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    val download = rememberMapDownload()
    val online = tr("إضافة المدن أونلاين غير متاحة بعد", "Adding cities online isn't available yet")
    Column(Modifier.offset(x.dp, y.dp).width(250.dp).glass(10, Color(0xF22B3945), Color(0x44A8C4D8)).padding(7.dp)) {
        T(MapPack.status ?: "OpenStreetMap", 14, Modifier.padding(6.dp), TextSecondary)
        Box(Modifier.fillMaxWidth().height(40.dp).tap(download), Alignment.Center) { T(tr("تنزيل / تحديث خرائط العراق", "Download / update Iraq maps"), 15, bold = true) }
        CITIES.forEachIndexed { i, c ->
            Row(
                Modifier.fillMaxWidth().height(33.dp)
                    .glass(6, if (i == state.city) Color(0x335DDCEB) else Color.Transparent, Color.Transparent)
                    .tap { onPick(i) }.padding(horizontal = 10.dp),
                Arrangement.End, Alignment.CenterVertically
            ) {
                T(tr(c.first, c.second), 15)
                Box(Modifier.padding(start = 10.dp).size(7.dp).glass(4, if (i == state.city) state.accent else Color.Transparent, Color.Transparent))
            }
        }
        Box(Modifier.padding(vertical = 5.dp).fillMaxWidth().height(1.dp).background(Color(0x33FFFFFF)))
        Box(
            Modifier.fillMaxWidth().height(32.dp).tap { Toast.makeText(context, online, Toast.LENGTH_SHORT).show() },
            Alignment.Center
        ) { T(tr("+ إضافة مدينة (أونلاين)", "+ Add city (online)"), 14) }
    }
}

@Composable
private fun rememberMapDownload(): () -> Unit {
    val context = LocalContext.current.applicationContext
    return { MapPack.download(context) }
}

/** الثيمات المفتوحة: الفضائي، القطري، الأفق. */
@Composable
private fun OpenStage(state: LauncherState, onCity: () -> Unit, onPalette: () -> Unit) {
    val glass = state.wallpaper == Wallpaper.GLASSHOUSE
    val themed = state.wallpaper == Wallpaper.THEME
    val light = themed && state.theme == LauncherTheme.DIAGONAL
    val v = state.vehicle
    val speedColor = if (state.isOverSpeed) AlertRed else if (light) Color(0xFF1B2D45) else Color.White

    // مركز السيارة وعرضها وحلقاتها لكل ثيم
    val car = when {
        glass -> intArrayOf(670, 527, 310, 672, 596, 200, 50)
        state.theme == LauncherTheme.HORIZON -> intArrayOf(671, 527, 314, 672, 592, 265, 52)
        state.theme == LauncherTheme.DIAGONAL -> intArrayOf(662, 396, (0.44f * 1344 * 1010 / 1280).toInt(), 662, 472, 265, 58)
        else -> intArrayOf(660, 391, (0.44f * 1344 * 1010 / 1280).toInt(), 661, 456, 265, 55)
    }
    var tires by remember { mutableStateOf(false) }
    Box(Modifier.offset(336.dp).size(1344.dp, 756.dp)) {
    SpeedReactiveRings(v.speedKmh, state.isOverSpeed, state.accent, car[3], car[4], car[5], car[6])
    CarImage(state, car[0], car[1], car[2])

    val chips = when {
        glass || state.theme == LauncherTheme.HORIZON -> listOf(
            Chip(452, 461, 541, 486), Chip(919, 461, 831, 486), Chip(416, 614, 511, 585), Chip(923, 614, 831, 585)
        )
        state.theme == LauncherTheme.DIAGONAL -> listOf(
            Chip(462, 240, 498, 350), Chip(881, 240, 855, 323), Chip(459, 566, 482, 491), Chip(884, 566, 847, 466)
        )
        else -> listOf(Chip(439, 232, 501, 338), Chip(894, 232, 837, 306), Chip(439, 547, 493, 491), Chip(894, 547, 839, 473))
    }
    Box(Modifier.at(car[0] - 170, car[1] - 90, 340, 180).tap { tires = !tires })
    if (tires || v.tireLow) TireChips(state, chips, light)
    }

    if (state.theme == LauncherTheme.HORIZON) {
        HorizonArcGauges(v.speedKmh, v.powerKw, state.isOverSpeed, state.accent)
        listOf(Triple(160, if (v.speedValid) "${v.speedKmh.toInt()}" else "--", "km/h"), Triple(1696, "${v.powerKw.toInt()}", "kW")).forEach { (x, n, unit) ->
            Column(Modifier.at(x, 515, 160, 130), horizontalAlignment = Alignment.CenterHorizontally) {
                T(n, 80, color = if (unit == "km/h") speedColor else Color.White, bold = true)
                T(unit, 17, color = TextSecondary)
            }
        }
    } else {
        val y = if (state.theme == LauncherTheme.DIAGONAL) 328 else 318
        val x = if (state.theme == LauncherTheme.DIAGONAL) 179 else 129
        Column(Modifier.at(x - 110, y - 20, 260, 200), horizontalAlignment = Alignment.CenterHorizontally) {
            T(if (v.speedValid) "${v.speedKmh.toInt()}" else "--", 120, color = speedColor, bold = true)
            T("km/h", 21, color = if (light) Color(0xFF5E7088) else Color(0xFF7FB4D4))
        }
    }

    val pill = if (light) Color(0xF2FFFFFF) else Color(0xCC24333F)
    if (themed) Box(Modifier.at(1940, 112, 52, 52).glass(14, pill).tap(onCity), Alignment.Center) {
        Ic(Icons.Default.MoreVert, if (light) Color(0xFF22344A) else TextPrimary, 34)
    }

    val (px, py) = when (state.theme) {
        LauncherTheme.DIAGONAL -> 179 to 576
        LauncherTheme.HORIZON -> 228 to 716
        else -> 129 to 581
    }
    PaletteButton(px, py, light, onPalette)
}

// الثيم الكلاسيكي 2016×756
private fun polar(c: Offset, deg: Float, r: Float): Offset {
    val a = Math.toRadians(deg.toDouble())
    return Offset(c.x + (cos(a) * r).toFloat(), c.y + (sin(a) * r).toFloat())
}

@Composable
private fun ClassicStage(state: LauncherState, update: Update, onCity: () -> Unit, onPalette: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var tires by remember { mutableStateOf(false) }
    var gears by remember { mutableStateOf(false) }
    val v = state.vehicle
    fun Modifier.card() = glass(24, Color(0xFF213542), state.accent.copy(alpha = 0.45f), Color(0xFF101B26))

    Box(Modifier.at(30, 106, 560, 534).card())
    Box(Modifier.at(1426, 106, 560, 534).card())
    Box(Modifier.at(614, 380, 788, 260).card())
    Box(Modifier.at(1340, 118, 50, 50).tap(onCity), Alignment.Center) { Ic(Icons.Default.MoreVert, TextPrimary, 34) }
    SpeedReactiveRings(v.speedKmh, state.isOverSpeed, state.accent, 1008, 585, 250, 44)
    CarImage(state, 1008, 515, 350)
    Box(Modifier.at(828, 420, 360, 200).tap { tires = !tires })
    if (tires || v.tireLow) TireChips(state, listOf(Chip(700, 440, 860, 490), Chip(1316, 440, 1160, 480), Chip(700, 590, 860, 565), Chip(1316, 590, 1150, 565)), false, 120, 40, 18)

    val speed by animateFloatAsState(v.speedKmh.coerceIn(0f, 160f), tween(400), label = "s")
    LuxDial(Offset(310f, 360f), state.accent, speed / 160f, (0..8).map { "${it * 20}" }, redFrom = 0.75f)
    Column(Modifier.at(210, 285, 200, 130), horizontalAlignment = Alignment.CenterHorizontally) {
        T(if (v.speedValid) "${v.speedKmh.toInt()}" else "--", 72, color = if (state.isOverSpeed) AlertRed else Color.White, bold = true)
        T("km/h", 20, color = TextSecondary)
    }
    Row(
        Modifier.offset(if (gears) 208.dp else 278.dp, 448.dp).animateContentSize().height(64.dp).tap { gears = !gears },
        Arrangement.spacedBy(4.dp)
    ) {
        (if (gears) listOf("P", "R", "N", "D") else listOf(v.gear)).forEach { g ->
            val on = g == v.gear
            Box(Modifier.size(if (gears) 48.dp else 64.dp, 64.dp).glass(14, if (on) state.accent.copy(alpha = 0.3f) else Color(0xFF17222D), if (on) state.accent else Color(0x55A8C4D8)), Alignment.Center) {
                T(g, 34, color = if (on) state.accent else TextSecondary, bold = true)
            }
        }
    }
    PaletteButton(310, 608, false, onPalette)

    val c = Offset(1706f, 345f)
    AnimatedContent(tab, transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(250)) }, label = "dial") { t ->
        Box(Modifier.fillMaxSize()) {
            when (t) {
                0 -> ChronoDial(state, c)
                1 -> {
                    val p = v.batteryPercent
                    LuxDial(c, if (p < 20) AlertRed else if (p < 50) AlertAmber else Color(0xFF4ADE80), p.coerceAtLeast(0) / 100f, (0..5).map { "${it * 20}" })
                    DialText(c, if (p < 0) "--" else "$p%", if (state.rangeKm < 0) "-- km" else "${state.rangeKm} km")
                }
                2 -> {
                    LuxDial(c, if (v.powerKw < 0) Color(0xFF34D399) else state.accent, (v.powerKw.coerceIn(-100f, 150f) + 100f) / 250f, listOf("-100", "-50", "0", "50", "100", "150"), redFrom = 0.8f)
                    DialText(c, "${v.powerKw.toInt()}", "kW")
                }
                else -> {
                    LuxDial(c, state.accent, null, listOf("SW", "W", "NW", "N", "NE", "E", "SE"))
                    DialText(c, "N", tr("البوصلة", "Compass"))
                }
            }
        }
    }
    listOf(tr("ساعة", "Clock"), tr("شحن", "Charge"), tr("طاقة", "Power"), tr("بوصلة", "Compass")).forEachIndexed { i, s ->
        Box(
            Modifier.at(1486 + i * 110, 582, 106, 48).glass(24, if (tab == i) state.accent else Color(0x33101820), Color.Transparent).tap { tab = i },
            Alignment.Center
        ) { T(s, 20, color = if (tab == i) Color(0xFF08202A) else TextPrimary, bold = true) }
    }
}

/** الإطار الفاخر المشترك: هالة، حافة معدنية، علامات مضيئة، عقرب متوهج. */
private fun DrawScope.bezel(c: Offset, accent: Color) {
    drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent), c, 262f), 262f, c)
    drawCircle(Brush.linearGradient(listOf(Color.White, Color(0xFF4B5862), Color(0xFFC5D0D8), Color(0xFF2B343C)), c - Offset(225f, 225f), c + Offset(225f, 225f)), 225f, c)
    drawCircle(Color(0xFF0A1016), 209f, c)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF2C414F), Color(0xFF0C141C)), c, 205f), 205f, c)
    drawCircle(accent.copy(alpha = 0.6f), 200f, c, style = Stroke(2f))
}

@Composable
private fun LuxDial(c: Offset, accent: Color, value: Float?, labels: List<String>, redFrom: Float = 2f) {
    Canvas(Modifier.fillMaxSize()) {
        scale(1.dp.toPx(), Offset.Zero) {
            bezel(c, accent)
            for (i in 0..60) {
                val f = i / 60f
                val d = 135f + f * 270f
                val col = if (f >= redFrom) AlertRed else accent
                val len = if (i % 5 == 0) 24f else 12f
                drawLine(col.copy(alpha = 0.25f), polar(c, d, 195f), polar(c, d, 195f - len), 7f)
                drawLine(col, polar(c, d, 195f), polar(c, d, 195f - len), if (i % 5 == 0) 3.5f else 1.5f)
            }
            if (value != null) {
                val d = 135f + value * 270f
                val o = c - Offset(200f, 200f)
                val sz = androidx.compose.ui.geometry.Size(400f, 400f)
                drawArc(accent.copy(alpha = 0.3f), 135f, value * 270f, false, o, sz, style = Stroke(16f, cap = StrokeCap.Round))
                drawArc(accent, 135f, value * 270f, false, o, sz, style = Stroke(5f, cap = StrokeCap.Round))
                drawLine(accent.copy(alpha = 0.3f), polar(c, d, 105f), polar(c, d, 188f), 16f, StrokeCap.Round)
                drawLine(Color.White, polar(c, d, 105f), polar(c, d, 188f), 5f, StrokeCap.Round)
            }
        }
    }
    labels.forEachIndexed { i, s ->
        val p = polar(c, 135f + i * 270f / (labels.size - 1), 145f)
        T(s, 22, Modifier.at(p.x.toInt() - 30, p.y.toInt() - 15, 60, 32), bold = true)
    }
}

@Composable
private fun DialText(c: Offset, big: String, small: String) {
    Column(Modifier.at(c.x.toInt() - 100, c.y.toInt() - 60, 200, 130), horizontalAlignment = Alignment.CenterHorizontally) {
        T(big, 62, bold = true)
        T(small, 21, color = TextSecondary)
    }
}

@Composable
private fun ChronoDial(state: LauncherState, c: Offset) {
    val now = rememberNow()
    val cal = Calendar.getInstance().apply { time = now }
    Canvas(Modifier.fillMaxSize()) {
        scale(1.dp.toPx(), Offset.Zero) {
            bezel(c, state.accent)
            for (i in 0..59) {
                val d = i * 6f
                if (i % 5 == 0) {
                    drawLine(Color(0xFFDDE6EC), polar(c, d, 194f), polar(c, d, 156f), 11f)
                    drawLine(state.accent, polar(c, d, 190f), polar(c, d, 160f), 5f)
                } else drawLine(Color(0x99DDE6EC), polar(c, d, 194f), polar(c, d, 185f), 1.5f)
            }
            fun hand(turn: Float, len: Float, w: Float) {
                val d = turn - 90f
                drawLine(Color(0x66000000), c + Offset(4f, 6f), polar(c, d, len) + Offset(4f, 6f), w, StrokeCap.Round)
                drawLine(Color(0xFFE8EEF2), c, polar(c, d, len), w, StrokeCap.Round)
                drawLine(state.accent, polar(c, d, len * 0.4f), polar(c, d, len - 8f), w * 0.35f, StrokeCap.Round)
            }
            val m = cal.get(Calendar.MINUTE)
            hand((cal.get(Calendar.HOUR) + m / 60f) * 30f, 110f, 14f)
            hand(m * 6f, 165f, 10f)
            val sec = cal.get(Calendar.SECOND) * 6f - 90f
            drawLine(state.accent, polar(c, sec + 180f, 40f), polar(c, sec, 180f), 3f)
            drawCircle(Color(0xFFD8E0E6), 12f, c)
            drawCircle(state.accent, 5f, c)
        }
    }
    Image(painterResource(R.drawable.logo_wordmark), null, Modifier.at(c.x.toInt() - 60, c.y.toInt() - 100, 120, 30), contentScale = ContentScale.Fit)
    Box(Modifier.at(c.x.toInt() + 58, c.y.toInt() - 18, 92, 36).glass(6, Color(0xFF151A20), Color(0x88D8E0E6)), Alignment.Center) {
        T(SimpleDateFormat("EEE dd", Locale.US).format(now).uppercase(), 18, bold = true)
    }
}
