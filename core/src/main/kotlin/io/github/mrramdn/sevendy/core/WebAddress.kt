package io.github.mrramdn.sevendy.core

internal val WEB_SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)

/**
 * The link that a tap may open, or null when it is no address of a web page. [scheme] is empty when nobody wrote one.
 * Links from a message and links that are typed keep to the same rules, or the form would refuse an entry that nobody
 * touched.
 */
internal fun webAddress(scheme: String, address: String): String? {
    val host = address.substringBefore('/')
    return when {
        address.any { it.isWhitespace() } || '.' !in address || '@' in host -> null
        // Android knows "https", not the "Https" that a keyboard makes of it.
        scheme.isNotEmpty() -> scheme.lowercase() + address
        // "tel:" and other schemes.
        ':' in host -> null
        else -> "https://$address"
    }
}
