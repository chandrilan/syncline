package io.github.chandrilan.syncline.state

import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.Storage
import java.net.URI
import java.net.URISyntaxException

/** What a form for a storage asks for, built from rclone's own description. */
object StorageForm {
    /** Those with a form that was tried out, and what is enough for most people. */
    val TESTED = linkedMapOf(
        "webdav" to listOf("url", "user", "pass"),
        "sftp" to listOf("host", "user", "pass"),
        "smb" to listOf("host", "user", "pass"),
        "s3" to listOf("provider", "region", "endpoint", "access_key_id", "secret_access_key"),
    )

    data class Fields(val main: List<Provider.Option>, val advanced: List<Provider.Option>)

    fun fields(provider: Provider, values: Map<String, String>): Fields {
        val all = provider.optionsFor(values)
        val names = TESTED[provider.type]
        val main = if (names == null) all.filter { !it.advanced || it.required } else names.mapNotNull { name -> all.firstOrNull { it.name == name } }
        return Fields(main, all - main.toSet())
    }

    fun isReady(provider: Provider, values: Map<String, String>): Boolean {
        val least = TESTED[provider.type]?.first()
        return provider.optionsFor(values).all { option -> !option.required && option.name != least || !values[option.name].isNullOrBlank() || option.default.isNotEmpty() }
    }

    /** The storage from the form, with what people forget. */
    fun storage(provider: Provider, name: String, values: Map<String, String>): Storage {
        val address = values["url"].orEmpty()
        val more = when {
            // Without it rclone cannot set change times there, and a two-way sync would refuse to run.
            provider.type == "webdav" && values["vendor"].isNullOrBlank() && "/remote.php/" in address -> mapOf("vendor" to "nextcloud")
            else -> emptyMap()
        }
        return provider.configure(name, values + more)
    }

    /** What the form starts with when a storage gets a new login. Passwords stay out. */
    fun values(provider: Provider, storage: Storage): Map<String, String> {
        val secret = provider.options.filter { it.isSecret }.mapTo(mutableSetOf()) { it.name }
        return storage.options.filterKeys { it != "type" && it != Storage.TITLE && it != Storage.FORGOTTEN && it !in secret && !Provider.isSecret(it) }
    }

    /** The server, for the title and to find out whether it is at home. */
    fun host(options: Map<String, String>): String? {
        options["host"]?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        val address = (options["url"] ?: options["endpoint"])?.trim()?.ifEmpty { null } ?: return null
        return try {
            URI(if ("://" in address) address else "https://$address").host
        } catch (_: URISyntaxException) {
            null
        }
    }

    /** Whether the password would travel so that others can read it. */
    fun isUnprotected(type: String, values: Map<String, String>): Boolean =
        listOf("url", "endpoint").any { values[it].orEmpty().trim().startsWith("http://", ignoreCase = true) } ||
            type == "ftp" && listOf("tls", "explicit_tls").none { values[it] == "true" }

    /**
     * Whether a new login leads to the same files. If not, the last common state belongs to other files, and a two-way
     * sync would take everything for deleted.
     */
    fun isSameAccount(old: Storage, new: Storage): Boolean = !old.needsLogin && PLACE.all { old.options[it].orEmpty().trimEnd('/') == new.options[it].orEmpty().trimEnd('/') }

    private val PLACE = listOf("type", "url", "host", "port", "user", "domain", "provider", "endpoint", "region", "account", "username")
}
