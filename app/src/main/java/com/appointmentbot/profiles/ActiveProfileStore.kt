package com.appointmentbot.profiles

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface ActiveProfileStore {
    val activeId: StateFlow<String?>
    /** صف پروفایل‌های فعال برای پر کردن دسته‌ای (ترتیب حفظ می‌شود). */
    val queueIds: StateFlow<List<String>>
    fun set(id: String?)
    fun setQueue(ids: List<String>)
    fun clearQueue()
}

class SharedPrefsActiveProfileStore(context: Context) : ActiveProfileStore {
    private val prefs = context.applicationContext.getSharedPreferences("profiles_state", Context.MODE_PRIVATE)
    private val activeState = MutableStateFlow(prefs.getString("active", null))
    private val queueState = MutableStateFlow(readQueue())

    override val activeId: StateFlow<String?> = activeState
    override val queueIds: StateFlow<List<String>> = queueState

    @Synchronized
    override fun set(id: String?) {
        prefs.edit().apply { if (id == null) remove("active") else putString("active", id) }.apply()
        activeState.value = id
    }

    @Synchronized
    override fun setQueue(ids: List<String>) {
        val unique = ids.filter { it.isNotBlank() }.distinct()
        prefs.edit().putString("queue", unique.joinToString(",")).apply()
        queueState.value = unique
        if (unique.isNotEmpty()) {
            set(unique.first())
        }
    }

    @Synchronized
    override fun clearQueue() {
        prefs.edit().remove("queue").apply()
        queueState.value = emptyList()
    }

    private fun readQueue(): List<String> =
        prefs.getString("queue", null)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
}
