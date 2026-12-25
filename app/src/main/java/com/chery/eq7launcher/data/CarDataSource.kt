package com.chery.eq7launcher.data

import android.content.Context
import com.chery.eq7launcher.model.VehicleData

/** يقرأ من Android Automotive (CarPropertyManager) بالانعكاس. القيمة غير المتاحة تبقى فارغة، دون محاكاة. */
class CarDataSource(context: Context) {
    private val manager: Any? = runCatching {
        val c = Class.forName("android.car.Car")
        val car = c.getMethod("createCar", Context::class.java).invoke(null, context)
        c.getMethod("getCarManager", String::class.java).invoke(car, "property")
    }.getOrNull()

    private fun get(id: Int, area: Int = 0): Any? = runCatching {
        val m = manager!!
        val p = m.javaClass.getMethod("getProperty", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).invoke(m, id, area)!!
        p.javaClass.getMethod("getValue").invoke(p)
    }.getOrNull()

    private fun num(id: Int, area: Int = 0) = (get(id, area) as? Number)?.toFloat()

    fun read(): VehicleData {
        val speed = num(291504647)                 // تُستخدم كما هي دون ضرب في 3.6
        val level = num(291504905)
        val capacity = num(291504390)
        return VehicleData(
            speedKmh = kotlin.math.abs(speed ?: 0f), speedValid = speed != null,
            powerKw = -(num(291504908) ?: 0f) / 1_000_000f,
            batteryPercent = if (level != null && capacity != null && capacity > 0) (level * 100 / capacity).toInt() else -1,
            baseRangeCltcKm = num(291504904)?.let { (it / 1000).toInt() } ?: -1,
            outsideTempC = num(291505923)?.toInt(),
            tireBar = listOf(1, 2, 4, 8).map { a -> num(392168201, a)?.let { Math.round(it / 10f) / 10f } },
            gear = when ((get(289408000) as? Number)?.toInt()) { 1 -> "N"; 2 -> "R"; 4 -> "P"; 8 -> "D"; else -> "-" }
        )
    }

    companion object {
        val PERMISSIONS = arrayOf("SPEED", "ENERGY", "TIRES", "EXTERIOR_ENVIRONMENT", "POWERTRAIN", "INFO")
            .map { "android.car.permission." + if (it == "INFO") "CAR_INFO" else "CAR_$it" }.toTypedArray()
    }
}
