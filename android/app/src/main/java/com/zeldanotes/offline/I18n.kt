package com.zeldanotes.offline

import android.content.Context
import java.util.Locale

/**
 * App-level language, independent of the system locale. English is the default.
 * Both UI strings and the built-in web panel follow this setting.
 */
object I18n {
    const val EN = "en"
    const val ZH = "zh"

    @Volatile var lang: String = EN
        private set

    val isZh: Boolean get() = lang == ZH

    fun init(context: Context) {
        lang = Prefs(context).language
    }

    fun set(context: Context, code: String) {
        val normalized = if (code == ZH) ZH else EN
        lang = normalized
        Prefs(context).language = normalized
    }

    /** English first, Simplified Chinese second. */
    fun s(en: String, zh: String): String = if (isZh) zh else en

    fun f(en: String, zh: String, vararg args: Any?): String =
        String.format(Locale.US, s(en, zh), *args)

    fun currentName(): String = if (isZh) "简体中文" else "English"
    fun webLang(): String = if (isZh) "zh" else "en"
}
