package com.zeldanotes.offline

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("zelda_offline_prefs", Context.MODE_PRIVATE)

    var startOnBoot: Boolean
        get() = sp.getBoolean("start_on_boot", true)
        set(v) = sp.edit().putBoolean("start_on_boot", v).apply()

    var keepAwake: Boolean
        get() = sp.getBoolean("keep_awake", true)
        set(v) = sp.edit().putBoolean("keep_awake", v).apply()

    var selectedInterface: String?
        get() = sp.getString("selected_interface", null)?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("selected_interface", v).apply()

    var welcomeSeen: Boolean
        get() = sp.getBoolean("welcome_seen", false)
        set(v) = sp.edit().putBoolean("welcome_seen", v).apply()

    var rootGrantedOnce: Boolean
        get() = sp.getBoolean("root_granted_once", false)
        set(v) = sp.edit().putBoolean("root_granted_once", v).apply()

    /** "en" (default) or "zh". */
    var language: String
        get() = sp.getString("language", "en")?.let { if (it == "zh") "zh" else "en" } ?: "en"
        set(v) = sp.edit().putString("language", if (v == "zh") "zh" else "en").apply()
}
