package com.zirakusa.stone.nativeapp.data.persistence

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Languages with a complete translation in res/values-xx (Spanish, res/values, is the default), named in their own
 * language and in the order of Android's own language list. Codes are the resource folder names: Hebrew `iw`,
 * Indonesian `in` and Filipino `tl` keep Android's old codes (values-iw, values-in, values-tl work on every
 * Android version) and Punjabi in Shahmukhi script is `pa-Arab` (values-b+pa+Arab). `tools/i18n.py check` keeps
 * this list, res/xml/locales_config.xml and the res folders in step.
 */
object StoneLanguages {
    val all = listOf(
        "es" to "Español", "en" to "English",
        "af" to "Afrikaans", "az" to "Azərbaycanca", "in" to "Bahasa Indonesia", "ms" to "Bahasa Melayu",
        "ca" to "Català", "da" to "Dansk", "de" to "Deutsch", "et" to "Eesti", "tl" to "Filipino",
        "fr" to "Français", "hr" to "Hrvatski", "zu" to "IsiZulu", "it" to "Italiano", "sw" to "Kiswahili",
        "lv" to "Latviešu", "lt" to "Lietuvių", "hu" to "Magyar", "nl" to "Nederlands", "uz" to "Oʻzbekcha",
        "pl" to "Polski", "pt" to "Português", "ro" to "Română", "sk" to "Slovenčina", "sl" to "Slovenščina",
        "fi" to "Suomi", "sv" to "Svenska", "vi" to "Tiếng Việt", "tk" to "Türkmen dili", "tr" to "Türkçe",
        "cs" to "Čeština", "el" to "Ελληνικά", "bg" to "Български", "ru" to "Русский", "sr" to "Српски",
        "tg" to "Тоҷикӣ", "uk" to "Українська",
        "iw" to "עברית", "ur" to "اردو", "ar" to "العربية", "fa" to "فارسی", "pa-Arab" to "پنجابی",
        "mr" to "मराठी", "hi" to "हिंदी", "bn" to "বাংলা", "pa" to "ਪੰਜਾਬੀ", "gu" to "ગુજરાતી", "ta" to "தமிழ்",
        "te" to "తెలుగు", "kn" to "ಕನ್ನಡ", "ml" to "മലയാളം", "th" to "ภาษาไทย", "lo" to "ພາສາລາວ",
        "my" to "မြန်မာစာ", "ka" to "ქართული", "am" to "አማርኛ", "km" to "ភាសាខ្មែរ",
        "zh" to "中文", "ja" to "日本語", "ko" to "한국어",
    )
    val codes = all.map { it.first }.toSet()

    /** Written right to left: Android mirrors the layout for them (android:supportsRtl). */
    val rightToLeft = setOf("iw", "ur", "ar", "fa", "pa-Arab")

    /** Stone's code for any spelling of a language ("he", "id", "fil", "pa-PK", "zh-TW"…), or null when not shipped. */
    fun normalize(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        return normalize(Locale.forLanguageTag(tag.trim().replace('_', '-')))
    }

    fun normalize(locale: Locale): String? {
        val code = when (val language = locale.language.lowercase()) {
            "he", "iw" -> "iw"
            "id", "in" -> "in"
            "fil", "tl" -> "tl"
            "pa" -> if (locale.script == "Arab" || locale.country == "PK") "pa-Arab" else "pa"
            else -> language
        }
        return code.takeIf { it in codes }
    }

    /** The Locale Stone's resources are looked up with. */
    fun locale(code: String): Locale = Locale.forLanguageTag(code)

    /** [base] con el idioma elegido en Stone, que puede no ser el del teléfono; [code] nulo: el guardado. */
    fun context(base: Context, code: String? = null): Context {
        val language = code ?: runCatching { StoneSettingsStore(base).read().language }.getOrDefault("es")
        val configuration = android.content.res.Configuration(base.resources.configuration)
        // setLocale also sets the layout direction: Arabic, Hebrew, Persian, Urdu and Shahmukhi read right to left.
        configuration.setLocale(locale(language))
        return base.createConfigurationContext(configuration)
    }

    /** Phone language when Stone has it, else Spanish; used until the user picks one. */
    fun deviceDefault(): String = runCatching {
        normalize(android.content.res.Resources.getSystem().configuration.locales[0])
    }.getOrNull() ?: "es"

    /** Android 13+: the language picked for Stone in the system settings, when Stone has it. */
    fun fromSystem(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val picked = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (picked == null || picked.isEmpty) null else normalize(picked[0])
        }.getOrNull()
    }

    /** Android 13+: keeps the system's «Idioma de la app» screen showing Stone's own choice. */
    fun tellSystem(context: Context, code: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching {
            val manager = context.getSystemService(LocaleManager::class.java) ?: return
            val current = manager.applicationLocales
            if (!current.isEmpty && normalize(current[0]) == code) return
            manager.applicationLocales = LocaleList.forLanguageTags(locale(code).toLanguageTag())
        }
    }
}

/**
 * Textos en el idioma elegido en Stone. La pantalla ya lo aplica sola; los avisos que nacen fuera de ella (reproductor,
 * notificaciones, widgets, Convertidor) deben usar esto o saldrían en el idioma del teléfono.
 */
val Context.words: android.content.res.Resources get() = StoneLanguages.context(this).resources
