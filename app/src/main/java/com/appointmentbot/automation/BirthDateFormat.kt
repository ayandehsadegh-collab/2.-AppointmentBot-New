package com.appointmentbot.automation

/**
 * Site requires birth date as yy/mm/dd (e.g. 85/04/12).
 * Never output yyyy-mm-dd for the form field.
 */
object BirthDateFormat {

    private val SITE = Regex("^(\\d{2})/(\\d{2})/(\\d{2})$")
    private val ISO = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")
    private val SLASH_FULL = Regex("^(\\d{4})/(\\d{2})/(\\d{2})$")

    /** Normalize any common input to yy/mm/dd or null if invalid. */
    fun toSiteFormat(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        SITE.matchEntire(s)?.let { m ->
            val yy = m.groupValues[1].toInt()
            val mm = m.groupValues[2].toInt()
            val dd = m.groupValues[3].toInt()
            return if (valid(yy, mm, dd)) format(yy, mm, dd) else null
        }
        ISO.matchEntire(s)?.let { m ->
            val yyyy = m.groupValues[1].toInt()
            val mm = m.groupValues[2].toInt()
            val dd = m.groupValues[3].toInt()
            val yy = yyyy % 100
            return if (valid(yy, mm, dd)) format(yy, mm, dd) else null
        }
        SLASH_FULL.matchEntire(s)?.let { m ->
            val yyyy = m.groupValues[1].toInt()
            val mm = m.groupValues[2].toInt()
            val dd = m.groupValues[3].toInt()
            val yy = yyyy % 100
            return if (valid(yy, mm, dd)) format(yy, mm, dd) else null
        }
        // digits only 6: yymmdd
        if (s.matches(Regex("\\d{6}"))) {
            val yy = s.substring(0, 2).toInt()
            val mm = s.substring(2, 4).toInt()
            val dd = s.substring(4, 6).toInt()
            return if (valid(yy, mm, dd)) format(yy, mm, dd) else null
        }
        return null
    }

    fun isValidSite(raw: String?): Boolean = toSiteFormat(raw) != null

    private fun valid(yy: Int, mm: Int, dd: Int): Boolean {
        if (mm !in 1..12) return false
        if (dd !in 1..31) return false
        if (yy !in 0..99) return false
        return true
    }

    private fun format(yy: Int, mm: Int, dd: Int): String =
        "%02d/%02d/%02d".format(yy, mm, dd)
}
