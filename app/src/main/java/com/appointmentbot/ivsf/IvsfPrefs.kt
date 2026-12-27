package com.appointmentbot.ivsf

import android.content.Context
import android.net.Uri

/** Only two settings groups persisted. */
class IvsfPrefs(context: Context) {
    private val p = context.getSharedPreferences("ivsf_prefs", Context.MODE_PRIVATE)

    var jsonUri: String?
        get() = p.getString("json_uri", null)
        set(v) = p.edit().putString("json_uri", v).apply()

    var jsonDisplayName: String
        get() = p.getString("json_name", "") ?: ""
        set(v) = p.edit().putString("json_name", v).apply()

    var htmlFolderUri: String?
        get() = p.getString("html_folder", null)
        set(v) = p.edit().putString("html_folder", v).apply()

    var scheduleHour: Int
        get() = p.getInt("sch_h", 3)
        set(v) = p.edit().putInt("sch_h", v).apply()

    var scheduleMinute: Int
        get() = p.getInt("sch_m", 30)
        set(v) = p.edit().putInt("sch_m", v).apply()

    var scheduleSecond: Int
        get() = p.getInt("sch_s", 0)
        set(v) = p.edit().putInt("sch_s", v).apply()

    /** Delay between applicants in seconds. */
    var gapSeconds: Int
        get() = p.getInt("gap_sec", 7)
        set(v) = p.edit().putInt("gap_sec", v).apply()

    var rangeFrom: Int
        get() = p.getInt("range_from", 1)
        set(v) = p.edit().putInt("range_from", v).apply()

    var rangeTo: Int
        get() = p.getInt("range_to", 0)
        set(v) = p.edit().putInt("range_to", v).apply()

    var scheduleEnabled: Boolean
        get() = p.getBoolean("sch_on", false)
        set(v) = p.edit().putBoolean("sch_on", v).apply()

    fun htmlFolderAsUri(): Uri? = htmlFolderUri?.let { Uri.parse(it) }
}
