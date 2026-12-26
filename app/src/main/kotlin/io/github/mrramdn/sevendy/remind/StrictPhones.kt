package io.github.mrramdn.sevendy.remind

private val STRICT_MAKERS = setOf("xiaomi", "redmi", "poco", "oppo", "vivo", "realme", "huawei")

/**
 * True when phones of this [maker] stop or freeze an app soon after it leaves the screen. Some of them also have a
 * setting "Mulai otomatis", and Android does not tell the app whether that is on.
 */
internal fun stopsApps(maker: String): Boolean = maker.lowercase() in STRICT_MAKERS
