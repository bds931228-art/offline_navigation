package com.chery.eq7launcher.nav

/** توحيد النص للبحث. يجب أن يطابق normalize() في maps/build_search.py */
fun normalizeSearch(s: String): String {
    val out = StringBuilder(s.length)
    for (c in s.lowercase()) {
        val x = when (c) {
            'أ', 'إ', 'آ', 'ٱ' -> 'ا'
            'ة' -> 'ه'
            'ى', 'ئ', 'ی' -> 'ي'
            'ؤ' -> 'و'
            'ک' -> 'ك'
            in '٠'..'٩' -> '0' + (c - '٠')
            in '۰'..'۹' -> '0' + (c - '۰')
            else -> c
        }
        if (x in '\u064B'..'\u065F' || x == '\u0670' || x == '\u0640') continue
        out.append(if (x.isLetterOrDigit()) x else ' ')
    }
    return out.toString().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
}
