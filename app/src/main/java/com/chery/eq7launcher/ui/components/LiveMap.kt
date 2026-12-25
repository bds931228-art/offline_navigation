package com.chery.eq7launcher.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import com.chery.eq7launcher.model.LauncherTheme
import com.chery.eq7launcher.nav.*
import com.chery.eq7launcher.ui.theme.*

/** خريطة الشاشة الرئيسية بمناطق تلاشٍ حسب الثيم. */
@Composable
fun LiveMap(theme: LauncherTheme, onOpenNavigation: () -> Unit) {
    val light = theme == LauncherTheme.DIAGONAL
    val control = remember { MapControl() }
    // المساحة ومناطق التلاشي: يسار، يمين، أعلى، أسفل (نسبة من العرض أو الارتفاع)
    val area = when (theme) {
        LauncherTheme.HORIZON -> intArrayOf(0, 60, 2016, 385)
        LauncherTheme.CLASSIC -> intArrayOf(590, 92, 836, 330)
        else -> intArrayOf(1240, 60, 776, 696)
    }
    val fade = when (theme) {
        LauncherTheme.HORIZON -> floatArrayOf(0.08f, 0.08f, 0.15f, 0.45f)
        LauncherTheme.CLASSIC -> floatArrayOf(0.18f, 0.18f, 0.18f, 0.35f)
        else -> floatArrayOf(0.5f, 0.04f, 0.2f, 0.3f)
    }
    Box(
        Modifier.at(area[0], area[1], area[2], area[3])
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to Color.Transparent, fade[0] to Color.Black, 1f - fade[1] to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0f to Color.Transparent, fade[2] to Color.Black, 1f - fade[3] to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }
    ) { NavMap(light, control) }
    Box(Modifier.at(area[0], area[1], area[2], area[3])) {
        val fg = if (light) Color(0xFF22344A) else Color.White
        val n = Nav.next
        val route = Nav.route
        val status = when {
            Nav.guiding && n != null ->
                "${arrow(n.first.type)}  ${distanceText(n.second, Nav.english)}  •  ${instruction(n.first, Nav.english)}"
            Nav.calculating -> tr("جارٍ حساب المسار…", "Routing…")
            route != null -> "${distanceText(route.distanceM, Nav.english)} • ${durationText(route.durationS, Nav.english)}  —  ${tr("اضغط لبدء الملاحة", "Tap to start")}"
            Nav.message != null -> Nav.message.orEmpty()
            Nav.position == null -> tr("الملاحة  •  بانتظار GPS", "Navigation  •  waiting for GPS")
            MapPack.installed == null -> tr("الملاحة  •  نزّل خرائط العراق", "Navigation  •  download Iraq maps")
            else -> tr("🔍  إلى أين؟", "🔍  Where to?")
        }
        Box(Modifier.align(Alignment.TopCenter).padding(top = 40.dp).tap(onOpenNavigation)) {
            T(status, 22, color = fg, bold = true)
        }
        T("© OpenStreetMap", 13, Modifier.align(Alignment.BottomStart).padding(start = 130.dp, bottom = 40.dp), fg)
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 70.dp, bottom = 40.dp)) {
            if (Nav.destination != null) Box(Modifier.tap { Nav.stop() }.padding(end = 30.dp)) { T("✕", 44, color = AlertRed) }
            Box(Modifier.tap { control.recenter++ }) { T("◎", 46, color = AlertAmber) }
        }
    }
}
