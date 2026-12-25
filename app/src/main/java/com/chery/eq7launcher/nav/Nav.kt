package com.chery.eq7launcher.nav

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max

/** حالة الملاحة المشتركة بين خريطة الرئيسية وشاشة الملاحة. تُقرأ وتُعدل على خيط الواجهة. */
object Nav {
    var position by mutableStateOf<Location?>(null)
        private set
    var route by mutableStateOf<Route?>(null)
        private set
    var destination by mutableStateOf<Place?>(null)
        private set
    var guiding by mutableStateOf(false)
        private set
    var calculating by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var muted by mutableStateOf(false)
        private set
    var english by mutableStateOf(false)

    /** المناورة القادمة والمسافة إليها، والمتبقي من المسار. */
    var next by mutableStateOf<Pair<Maneuver, Double>?>(null)
        private set
    var remainingM by mutableStateOf(0.0)
        private set
    var remainingS by mutableStateOf(0.0)
        private set

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var listening = false
    private var segment = 0
    private var offCount = 0
    private var lastReroute = 0L
    private var request = 0
    private var spoken = ""
    private var tts: TextToSpeech? = null
    private var voiceReady = false

    val here: LatLon? get() = position?.let { LatLon(it.latitude, it.longitude) }

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = update(l)
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
    }

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        prefs = app.getSharedPreferences("nav", Context.MODE_PRIVATE)
        muted = prefs.getBoolean("muted", false)
        MapPack.load(app)
    }

    /** يبدأ قراءة GPS بعد منح الإذن. آمن عند تكرار الاستدعاء. */
    @SuppressLint("MissingPermission")
    fun startLocation(): Boolean {
        if (listening) return true
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return false
        val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { p ->
            runCatching {
                manager.getLastKnownLocation(p)?.let { update(it) }
                manager.requestLocationUpdates(p, 1000L, 1f, listener)
                listening = true
            }
        }
        return listening
    }

    private fun update(l: Location) {
        // لا نترك الشبكة الأقل دقة تحل محل GPS حديث
        val old = position
        if (old != null && l.accuracy > old.accuracy * 3 && l.time - old.time < 10000) return
        position = l
        if (guiding) guide(l)
    }

    fun toggleMute() {
        muted = !muted
        prefs.edit().putBoolean("muted", muted).apply()
        if (muted) tts?.stop()
    }

    /** البيت والعمل. */
    fun saved(key: String): Place? {
        val v = prefs.getString(key, null)?.split('|') ?: return null
        val lat = v.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lon = v.getOrNull(1)?.toDoubleOrNull() ?: return null
        return Place(v.drop(2).joinToString("|"), "", "saved", LatLon(lat, lon))
    }

    fun save(key: String, p: Place) {
        prefs.edit().putString(key, "${p.pos.lat}|${p.pos.lon}|${p.name}").apply()
    }

    fun preview(to: Place) {
        destination = to
        guiding = false
        calculate(null)
    }

    private fun calculate(heading: Float?) {
        val from = here ?: run { message = "بانتظار إشارة GPS لحساب المسار"; return }
        val to = destination ?: return
        val pack = MapPack.installed
        val id = ++request
        calculating = true
        message = null
        worker.execute {
            val result = runCatching { Router.route(app, pack, from, to.pos, heading) }
            main.post {
                if (id != request) return@post
                calculating = false
                result.onSuccess { r ->
                    route = r
                    segment = 0
                    offCount = 0
                    spoken = ""
                    remainingM = r.distanceM
                    remainingS = r.durationS
                    next = null
                    position?.let { if (guiding) guide(it) }
                }.onFailure {
                    message = if (pack == null) "تعذر حساب المسار. نزّل خرائط العراق للعمل دون إنترنت"
                    else "لا يوجد مسار سيارة إلى هذه النقطة (${it.message?.take(60)})"
                }
            }
        }
    }

    /** بعد وصول GPS أو فشل سابق. */
    fun retry() = calculate(null)

    fun startGuidance() {
        val l = position ?: return
        if (route == null) return
        guiding = true
        spoken = ""
        prepareVoice()
        guide(l)
    }

    fun stop() {
        request++
        calculating = false
        guiding = false
        route = null
        destination = null
        next = null
        message = null
        tts?.stop()
    }

    private fun guide(l: Location) {
        val r = route ?: return
        val p = LatLon(l.latitude, l.longitude)
        val m = matchRoute(r, p, segment)
        // خروج عن المسار: ثلاث قراءات دقيقة متتالية
        if (m.off > 50 && l.accuracy < 40) offCount++ else if (m.off <= 50) offCount = 0
        if (offCount >= 3 && !calculating && SystemClock.elapsedRealtime() - lastReroute > 8000) {
            lastReroute = SystemClock.elapsedRealtime()
            say(if (english) "Recalculating" else "جارٍ إعادة حساب المسار")
            calculate(if (l.hasBearing() && l.speed > 3) l.bearing else null)
            return
        }
        if (offCount > 0) return
        segment = m.segment
        remainingM = max(0.0, r.length - m.along)
        remainingS = if (r.length > 0) r.durationS * remainingM / r.length else 0.0
        if (remainingM < 30) {
            say(if (english) "You have arrived" else "وصلت إلى وجهتك")
            val name = destination?.name.orEmpty()
            stop()
            message = "وصلت إلى $name"
            return
        }
        val n = nextManeuver(r, m)
        next = n?.let { r.maneuvers[it.first] to it.second }
        if (n == null) return
        val (i, d) = n
        val far = max(300.0, l.speed * 20.0)
        val near = max(50.0, l.speed * 5.0)
        val text = instruction(r.maneuvers[i], english)
        if (d <= near && spoken != "$i:near") {
            spoken = "$i:near"
            say(text)
        } else if (d > near * 2 && d <= far && !spoken.startsWith("$i:")) {
            spoken = "$i:far"
            say(if (english) "In ${distanceText(d, true)}, $text" else "بعد ${distanceText(d, false)}، $text")
        }
    }

    private fun prepareVoice() {
        if (tts != null) return
        tts = TextToSpeech(app) { status ->
            if (status != TextToSpeech.SUCCESS) return@TextToSpeech
            val result = tts?.setLanguage(if (english) Locale.US else Locale("ar"))
            voiceReady = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
            if (!voiceReady) message = "لا يوجد صوت عربي في الشاشة، ثبّت محرك نطق Google"
        }
    }

    private fun say(text: String) {
        val engine = tts
        if (muted || !voiceReady || engine == null) return
        engine.language = if (english) Locale.US else Locale("ar")
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nav")
    }
}
