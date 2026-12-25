package com.chery.eq7launcher.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.chery.eq7launcher.nav.MapPack
import com.chery.eq7launcher.ui.theme.*

@Composable
private fun Action(label: String, color: Color = TextPrimary, onClick: () -> Unit) {
    Box(Modifier.width(520.dp).height(60.dp).glass(14, Color(0xFF232F3A), Color(0x405DDCEB)).tap(onClick), Alignment.Center) {
        T(label, 21, color = color, bold = true)
    }
}

/** إدارة خرائط العراق: تنزيل وتحديث واستيراد من USB وحذف. */
@Composable
fun MapDataPanel(onClose: () -> Unit) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) MapPack.importZip(context, uri)
    }
    val pack = MapPack.installed
    val update = MapPack.update
    val missing = tr("لا يوجد منتقي ملفات في هذه الشاشة", "No file picker on this unit")
    var note by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().glass(20, Color(0xFA101B24), Color(0x665DDCEB)).padding(20.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally
    ) {
        T(tr("خرائط العراق دون إنترنت", "Iraq offline maps"), 28, bold = true)
        T(
            if (pack == null) tr("غير مثبتة", "Not installed")
            else "${tr("المثبت: إصدار", "Installed:")} ${pack.version}",
            20, color = TextSecondary
        )
        (note ?: MapPack.status)?.let { T(it, 19, color = AlertAmber, lines = 2) }
        if (MapPack.busy) {
            Action(tr("إيقاف", "Stop"), AlertRed) { MapPack.cancel() }
        } else {
            if (update != null) Action("${tr("تنزيل التحديث", "Download update")} ${update.version} (${update.size / 1_000_000} MB)", AlertAmber) { MapPack.download(context) }
            else if (pack == null) Action(tr("تنزيل خرائط العراق", "Download Iraq maps")) { MapPack.download(context) }
            else Action(tr("البحث عن تحديث", "Check for update")) { MapPack.checkUpdate(context) }
            val side = remember { MapPack.sideloaded(context) }
            if (side != null) Action("${tr("تثبيت", "Install")} ${side.name}") { MapPack.importFile(context, side) }
            Action(tr("استيراد من USB أو الذاكرة", "Import from USB or storage")) {
                runCatching { pick.launch(arrayOf("application/zip", "application/octet-stream")) }.onFailure { note = missing }
            }
            if (pack != null) Action(if (confirmDelete) tr("اضغط مرة أخرى للحذف", "Tap again to delete") else tr("حذف الخرائط", "Delete maps"), AlertRed) {
                if (confirmDelete) MapPack.remove()
                confirmDelete = !confirmDelete
            }
        }
        Action(tr("إغلاق", "Close"), onClick = onClose)
    }
}
