package com.mahmoud.somimusic.ai

import android.content.Context
import com.mahmoud.somimusic.auth.EncryptedPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the listener chose on the studio's Settings tab. A key and a model belong to one provider. */
data class SomiAiSettings(
    val provider: AiProvider = AiProvider.GEMINI,
    private val keys: Map<AiProvider, String> = emptyMap(),
    private val models: Map<AiProvider, String> = emptyMap(),
) {
    val hasKey: Boolean get() = keyFor(provider).isNotEmpty()

    fun keyFor(provider: AiProvider): String = keys[provider].orEmpty()

    fun modelFor(provider: AiProvider): String = models[provider].orEmpty()

    fun with(provider: AiProvider, key: String, model: String) = SomiAiSettings(
        provider = provider,
        keys = keys + (provider to key.trim()),
        models = models + (provider to model.trim()),
    )

    /** The listener's own model first, then the provider's. */
    internal fun modelsToTry(): List<String> =
        (listOf(modelFor(provider)) + provider.models).filter { it.isNotEmpty() }.distinct()

    /** Without the keys, which a data class would print into any log this ends up in. */
    override fun toString(): String = "SomiAiSettings(provider=$provider, hasKey=$hasKey)"
}

/**
 * [SomiAiSettings] on disk, in [EncryptedPrefs] because it holds API keys.
 *
 * Suspending throughout: opening that store goes through the Android Keystore,
 * which takes long enough to drop frames on the main thread.
 */
internal class SomiAiSettingsStore(context: Context) {
    private val appContext = context.applicationContext

    private fun prefs() = EncryptedPrefs.open(appContext, "somi_ai_secure_prefs", "somi_ai_secure_prefs_plain")

    suspend fun load(): SomiAiSettings = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = prefs()
            val provider = AiProvider.entries.firstOrNull { it.name == prefs.getString("provider", null) }
                ?: AiProvider.GEMINI
            // Before keys and models were kept per provider there was one of
            // each, and both belonged to whichever provider was chosen.
            fun read(name: String, legacy: String) = AiProvider.entries.associateWith { each ->
                prefs.getString("${name}_${each.name.lowercase()}", null)
                    ?: prefs.getString(legacy, null).takeIf { each == provider }.orEmpty()
            }
            SomiAiSettings(provider, read("api_key", "api_key"), read("model", "custom_model"))
        }.getOrDefault(SomiAiSettings())
    }

    suspend fun save(settings: SomiAiSettings): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val edit = prefs().edit()
                .putString("provider", settings.provider.name)
                .remove("api_key")
                .remove("custom_model")
            AiProvider.entries.forEach {
                edit.putString("api_key_${it.name.lowercase()}", settings.keyFor(it))
                edit.putString("model_${it.name.lowercase()}", settings.modelFor(it))
            }
            edit.commit()
        }.getOrDefault(false)
    }
}
