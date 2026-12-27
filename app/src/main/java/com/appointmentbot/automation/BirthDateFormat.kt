package com.appointmentbot.automation

/** Site birth date must be yy/mm/dd e.g. 85/04/12 */
object BirthDateFormat {
    private val SITE_SLASH = Regex("^(\\d{2})/(\\d{2})/(\\d{2})$")
    private val SITE_DASH = Regex("^(\\d{2})-(\\d{2})-(\\d{2})$")
    private val ISO = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")
    private val SLASH_FULL = Regex("^(\\d{4})/(\\d{2})/(\\d{2})$")
    private val LOOSE = Regex("^(\\d{2,4})[/\\-.](\\d{1,2})[/\\-.](\\d{1,2})$")

    fun toSiteFormat(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        SITE_SLASH.matchEntire(s)?.let {
            return pack(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt())
        }
        SITE_DASH.matchEntire(s)?.let {
            return pack(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt())
        }
        ISO.matchEntire(s)?.let {
            return pack(it.groupValues[1].toInt() % 100, it.groupValues[2].toInt(), it.groupValues[3].toInt())
        }
        SLASH_FULL.matchEntire(s)?.let {
            return pack(it.groupValues[1].toInt() % 100, it.groupValues[2].toInt(), it.groupValues[3].toInt())
        }
        if (s.matches(Regex("\\d{6}"))) {
            return pack(s.substring(0, 2).toInt(), s.substring(2, 4).toInt(), s.substring(4, 6).toInt())
        }
        LOOSE.matchEntire(s)?.let {
            var y = it.groupValues[1].toInt()
            if (y > 99) y %= 100
            return pack(y, it.groupValues[2].toInt(), it.groupValues[3].toInt())
        }
        return null
    }

    fun isValidSite(raw: String?) = toSiteFormat(raw) != null

    private fun pack(yy: Int, mm: Int, dd: Int): String? {
        if (yy !in 0..99 || mm !in 1..12 || dd !in 1..31) return null
        return "%02d/%02d/%02d".format(yy, mm, dd)
    }
}
