package com.appointmentbot.capmonster

import android.content.Context
import com.appointmentbot.capmonster.api.CapMonsterApiFactory
import com.appointmentbot.capmonster.data.CapMonsterRepository
import com.appointmentbot.capmonster.data.FileRequestHistoryStore
import com.appointmentbot.capmonster.data.SharedPrefsCapMonsterSettingsStore
import com.appointmentbot.capmonster.security.KeystoreApiKeyStore
import java.io.File

/** Minimal service locator until a DI framework is introduced. */
object CapMonsterGraph {
    @Volatile private var instance: CapMonsterRepository? = null

    fun repository(context: Context): CapMonsterRepository =
        instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

    private fun build(app: Context) = CapMonsterRepository(
        api = CapMonsterApiFactory.create(),
        keyStore = KeystoreApiKeyStore(app),
        settingsStore = SharedPrefsCapMonsterSettingsStore(app),
        historyStore = FileRequestHistoryStore(File(app.filesDir, "capmonster_history.json")),
    )
}
