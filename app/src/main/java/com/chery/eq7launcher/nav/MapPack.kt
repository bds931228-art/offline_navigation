package com.chery.eq7launcher.nav

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chery.eq7launcher.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/** حزمة خرائط مثبتة: خريطة العرض + شبكة التوجيه + البحث. */
class Pack(val dir: File, val version: String) {
    val map get() = File(dir, "map.mbtiles")
    val routing get() = File(dir, "routing.tar")
    val search get() = File(dir, "search.db")
}

class Remote(val version: String, val file: String, val size: Long, val unpacked: Long, val sha256: String)

object MapPack {
    var installed by mutableStateOf<Pack?>(null)
        private set
    var update by mutableStateOf<Remote?>(null)
        private set
    var status by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    @Volatile private var cancelled = false

    private val main = Handler(Looper.getMainLooper())
    private fun say(s: String?) { main.post { status = s } }

    private val FILES = listOf("pack.json", "map.mbtiles", "routing.tar", "search.db")

    private fun root(c: Context) = File(c.noBackupFilesDir, "maps").apply { mkdirs() }

    private fun read(dir: File): Pack? = runCatching {
        if (FILES.any { !File(dir, it).isFile }) null
        else Pack(dir, JSONObject(File(dir, "pack.json").readText()).getString("version"))
    }.getOrNull()

    /** يختار أحدث تثبيت مكتمل ويحذف ما عداه. */
    fun load(c: Context) {
        if (installed != null || busy) return
        val dirs = root(c).listFiles { f -> f.isDirectory }.orEmpty().sortedByDescending { it.name }
        val pack = dirs.filter { it.name.startsWith("pack-") }.firstNotNullOfOrNull { read(it) }
        dirs.filter { it != pack?.dir }.forEach { it.deleteRecursively() }
        installed = pack
    }

    private fun open(url: String, from: Long = 0): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            setRequestProperty("User-Agent", "CheryEQ7Launcher")
            if (from > 0) setRequestProperty("Range", "bytes=$from-")
        }

    private fun fetchManifest(): Remote {
        val con = open(BuildConfig.MAPS_URL + "manifest.json")
        if (con.responseCode != 200) throw IOException("HTTP ${con.responseCode}")
        val j = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
        if (j.getInt("format") != 1) throw IOException("حدّث اللانشر أولاً")
        val name = j.getString("file")
        if (!name.matches(Regex("[A-Za-z0-9._-]+\\.zip"))) throw IOException("اسم ملف غير صالح")
        return Remote(j.getString("version"), name, j.getLong("size"), j.getLong("unpacked"), j.getString("sha256"))
    }

    /** quiet: فحص تلقائي مرة في اليوم دون رسائل. */
    fun checkUpdate(c: Context, quiet: Boolean = false) {
        if (busy) return
        if (BuildConfig.MAPS_URL.isEmpty()) {
            if (!quiet) status = "لا يوجد رابط تحديث في هذه النسخة، استخدم الاستيراد من USB"
            return
        }
        val prefs = c.getSharedPreferences("nav", Context.MODE_PRIVATE)
        if (quiet && System.currentTimeMillis() - prefs.getLong("checked", 0) < 86_400_000L) return
        if (!quiet) status = "جارٍ البحث عن تحديث…"
        thread {
            runCatching { fetchManifest() }.onSuccess { r ->
                prefs.edit().putLong("checked", System.currentTimeMillis()).apply()
                main.post {
                    update = r.takeIf { it.version > (installed?.version ?: "") }
                    if (!quiet) status = if (update == null) "خرائطك هي الأحدث" else null
                }
            }.onFailure { if (!quiet) say("تعذر الاتصال بخادم الخرائط: ${it.message}") }
        }
    }

    private fun work(label: String, job: () -> Unit) {
        if (busy) return
        busy = true
        cancelled = false
        status = label
        thread {
            runCatching(job).onFailure { say(if (cancelled) "أُوقف. يمكنك الإكمال لاحقاً" else "فشل: ${it.message}") }
            main.post { busy = false }
        }
    }

    fun cancel() { cancelled = true }

    private fun need(c: Context, bytes: Long) {
        val free = StatFs(root(c).path).availableBytes
        if (free < bytes + 200_000_000L) {
            throw IOException("المساحة غير كافية، المطلوب ${(bytes + 200_000_000L) / 1_000_000} ميغابايت")
        }
    }

    /** تنزيل يُستكمل بعد الانقطاع، ثم تحقق من البصمة، ثم تثبيت. */
    fun download(context: Context) {
        val c = context.applicationContext
        if (BuildConfig.MAPS_URL.isEmpty()) {
            status = "لا يوجد رابط تنزيل في هذه النسخة، استخدم الاستيراد من USB"
            return
        }
        work("جارٍ التنزيل…") {
            val r = fetchManifest()
            val part = File(root(c), "${r.sha256.take(16)}.part")
            root(c).listFiles { f -> f.name.endsWith(".part") && f != part }.orEmpty().forEach { it.delete() }
            var have = part.length()
            need(c, r.size - have + r.unpacked)
            if (have < r.size) {
                val con = open(BuildConfig.MAPS_URL + r.file, have)
                val code = con.responseCode
                if (code != 200 && code != 206) throw IOException("HTTP $code")
                if (code == 200) have = 0
                con.inputStream.use { input ->
                    FileOutputStream(part, code == 206).use { out ->
                        val buf = ByteArray(1 shl 16)
                        var shown = 0L
                        while (true) {
                            if (cancelled) throw IOException("cancelled")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            have += n
                            if (have - shown > 2_000_000L) {
                                shown = have
                                say("تنزيل ${have * 100 / r.size}% من ${r.size / 1_000_000} ميغابايت")
                            }
                        }
                    }
                }
            }
            say("جارٍ التحقق…")
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(part).use { input ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (hex != r.sha256) {
                if (part.length() >= r.size) part.delete()
                throw IOException("الملف غير مكتمل أو تالف، أعد المحاولة")
            }
            FileInputStream(part).use { install(c, it) }
            part.delete()
        }
    }

    fun importZip(context: Context, uri: Uri) {
        val c = context.applicationContext
        work("جارٍ الاستيراد…") {
            val input = c.contentResolver.openInputStream(uri) ?: throw IOException("تعذر فتح الملف")
            input.use { install(c, it) }
        }
    }

    /** بديل لمنتقي الملفات: أي iraq-maps*.zip في Android/data/<التطبيق>/files */
    fun sideloaded(c: Context): File? = c.getExternalFilesDir(null)
        ?.listFiles { f -> f.name.startsWith("iraq-maps") && f.name.endsWith(".zip") }
        ?.maxByOrNull { it.name }

    fun importFile(context: Context, file: File) {
        val c = context.applicationContext
        work("جارٍ الاستيراد…") { FileInputStream(file).use { install(c, it) } }
    }

    private fun install(c: Context, input: InputStream) {
        val incoming = File(root(c), "incoming")
        incoming.deleteRecursively()
        incoming.mkdirs()
        var written = 0L
        var shown = 0L
        ZipInputStream(input.buffered(1 shl 16)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name !in FILES) continue // أسماء ثابتة فقط: لا مسارات من داخل الأرشيف
                FileOutputStream(File(incoming, entry.name)).use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        if (cancelled) throw IOException("cancelled")
                        val n = zip.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        if (written - shown > 5_000_000L) {
                            shown = written
                            need(c, 0)
                            say("تثبيت ${written / 1_000_000} ميغابايت")
                        }
                    }
                }
            }
        }
        val next = File(root(c), "pack-${System.currentTimeMillis()}")
        if (read(incoming) == null || !incoming.renameTo(next)) {
            incoming.deleteRecursively()
            throw IOException("ليست حزمة خرائط صالحة")
        }
        val pack = read(next) ?: throw IOException("ليست حزمة خرائط صالحة")
        main.post {
            val old = installed
            installed = pack
            update = update?.takeIf { it.version > pack.version }
            status = "تم تثبيت خرائط ${pack.version}"
            // الملفات المفتوحة تبقى صالحة حتى إغلاقها
            old?.dir?.deleteRecursively()
        }
    }

    fun remove() {
        if (busy) return
        val old = installed ?: return
        installed = null
        old.dir.deleteRecursively()
        status = "حُذفت الخرائط"
    }
}
