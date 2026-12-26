package com.dayflow.app.core.util

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.dayflow.app.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.first
import java.util.Locale

@Composable
fun DayflowLocaleProvider(
    languageCode: String,
    content: @Composable () -> Unit
) {
    val configuration = LocalConfiguration.current
    val baseContext = LocalContext.current
    val localeConfiguration = remember(configuration, languageCode) {
        Configuration(configuration).apply {
            setLocale(
                when (languageCode) {
                    "de" -> Locale.GERMAN
                    "es" -> Locale("es")
                    else -> Locale.ENGLISH
                }
            )
        }
    }
    val localizedContext = remember(baseContext, localeConfiguration) {
        baseContext.createConfigurationContext(localeConfiguration)
    }

    // Overriding LocalContext with a configuration-wrapped context breaks
    // androidx.activity's fallback that unwraps LocalContext to find the
    // hosting ActivityResultRegistryOwner (the Activity). Remember the
    // owner from the original context and provide it explicitly, so
    // rememberLauncherForActivityResult keeps working inside localized
    // content (e.g. permission launchers in the Settings screen).
    val registryOwner = baseContext.findActivityResultRegistryOwner()

    if (registryOwner != null) {
        CompositionLocalProvider(
            LocalConfiguration provides localeConfiguration,
            LocalContext provides localizedContext,
            LocalActivityResultRegistryOwner provides registryOwner,
            content = content
        )
    } else {
        CompositionLocalProvider(
            LocalConfiguration provides localeConfiguration,
            LocalContext provides localizedContext,
            content = content
        )
    }
}

private tailrec fun Context.findActivityResultRegistryOwner(): ActivityResultRegistryOwner? {
    if (this is ActivityResultRegistryOwner) return this
    val unwrapped = (this as? ContextWrapper)?.baseContext ?: return null
    return unwrapped.findActivityResultRegistryOwner()
}

/** Takes over a language picked for Dayflow in the Android settings (Android 13+). */
suspend fun adoptAppLocale(context: Context, preferences: PreferencesRepository) {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
    val locales = context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales ?: return
    if (locales.isEmpty) return
    val language = locales[0].language
    if (language in setOf("en", "de", "es") && language != preferences.getLanguage().first()) preferences.setLanguage(language)
}

/**
 * Applies the in-app language system-wide for this app (Android 13+), so
 * dialogs, notifications and services follow it too. Older devices rely on
 * [DayflowLocaleProvider] for screens.
 */
fun applyAppLocale(context: Context, languageCode: String) {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
    val manager = context.getSystemService(android.app.LocaleManager::class.java) ?: return
    val wanted = android.os.LocaleList.forLanguageTags(languageCode)
    if (manager.applicationLocales.toLanguageTags() != wanted.toLanguageTags()) {
        manager.applicationLocales = wanted
    }
}
