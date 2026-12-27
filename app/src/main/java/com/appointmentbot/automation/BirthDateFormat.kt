package com.appointmentbot.automation

/**
 * Site requires birth date strictly as: yy/mm/dd
 * Example: 85/04/12
 *
 * Accepts common stored forms and always outputs slash form — never yyyy-mm-dd or yy-mm-dd.
 */
object BirthDateFormat {

    private val SITE_SLASH = Regex("^(\\d{2})/(\\d{2})/(\\d{2})$")
    private val SITE_DASH = Regex("^(\\d{2})-(\\d{2})-(\\d{2})$") // yy-mm-dd → convert
    private val ISO = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")
    private val SLASH_FULL = Regex("^(\\d{4})/(\\d{2})/(\\d{2})$")
    private val LOOSE = Regex("^(\\d{2,4})[/\\-.](\\d{1,2})[/\\-.](\\d{1,2})$")

    /** Normalize to yy/mm/dd or null if invalid. */
    fun toSiteFormat(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null

        SITE_SLASH.matchEntire(s)?.let { m ->
            return pack(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        SITE_DASH.matchEntire(s)?.let { m ->
            return pack(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        ISO.matchEntire(s)?.let { m ->
            val yyyy = m.groupValues[1].toInt()
            return pack(yyyy % 100, m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        SLASH_FULL.matchEntire(s)?.let { m ->
            val yyyy = m.groupValues[1].toInt()
            return pack(yyyy % 100, m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        if (s.matches(Regex("\\d{6}"))) {
            return pack(
                s.substring(0, 2).toInt(),
                s.substring(2, 4).toInt(),
                s.substring(4, 6).toInt(),
            )
        }
        LOOSE.matchEntire(s)?.let { m ->
            var y = m.groupValues[1].toInt()
            val mm = m.groupValues[2].toInt()
            val dd = m.groupValues[3].toInt()
            if (y > 99) y %= 100
            return pack(y, mm, dd)
        }
        return null
    }

    fun isValidSite(raw: String?): Boolean = toSiteFormat(raw) != null

    /** True if already exactly yy/mm/dd */
    fun isExactSiteFormat(raw: String?): Boolean =
        raw != null && SITE_SLASH.matches(raw.trim()) && toSiteFormat(raw) != null

    private fun pack(yy: Int, mm: Int, dd: Int): String? {
        if (yy !in 0..99 || mm !in 1..12 || dd !in 1..31) return null
        return "%02d/%02d/%02d".format(yy, mm, dd)
    }
}
