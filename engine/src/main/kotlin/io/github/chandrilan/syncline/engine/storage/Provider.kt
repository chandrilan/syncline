package io.github.chandrilan.syncline.engine.storage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A kind of storage as `rclone config providers` describes it. Forms are built from this. */
@Serializable
public data class Provider(
    @SerialName("Name") val type: String,
    @SerialName("Description") val description: String,
    @SerialName("Options") val options: List<Option> = emptyList(),
    @SerialName("Hide") val hidden: Boolean = false,
) {
    @Serializable
    public data class Option(
        @SerialName("Name") val name: String,
        @SerialName("Help") val help: String = "",
        /** Kinds of this storage that the option is for, for example `AWS,Minio` or `!AWS`. Empty means all. */
        @SerialName("Provider") val onlyFor: String = "",
        @SerialName("DefaultStr") val default: String = "",
        @SerialName("Examples") val examples: List<Example>? = null,
        @SerialName("Required") val required: Boolean = false,
        @SerialName("IsPassword") val isPassword: Boolean = false,
        @SerialName("Sensitive") val isSensitive: Boolean = false,
        @SerialName("Hide") val hide: Int = 0,
        @SerialName("Advanced") val advanced: Boolean = false,
        @SerialName("Exclusive") val exclusive: Boolean = false,
        @SerialName("Type") val type: String = "string",
    ) {
        /** The first sentence of rclone's explanation. */
        val title: String get() = help.substringBefore('\n').trim().removeSuffix(".")

        /** Whether it opens the storage. rclone itself only marks some of these as passwords. */
        val isSecret: Boolean get() = isPassword || type != "bool" && isSecret(name)

        public fun isFor(kind: String?): Boolean = matches(onlyFor, kind)

        public fun examplesFor(kind: String?): List<Example> = examples.orEmpty().filter { matches(it.onlyFor, kind) }
    }

    @Serializable
    public data class Example(
        @SerialName("Value") val value: String,
        @SerialName("Help") val help: String = "",
        @SerialName("Provider") val onlyFor: String = "",
    )

    /** Whether a login and a password, key or token are enough. The others need rclone's own login in a browser. */
    val usesCredentials: Boolean
        get() = !hidden && type !in NO_TARGET && type !in ASKS_BACK && options.none { it.name == "token" || it.name == "token_url" }

    /** @param values what the form holds, which decides about options for one kind of storage only */
    public fun optionsFor(values: Map<String, String>): List<Option> {
        val kind = values["provider"]
        return options.filter { it.hide == 0 && it.name !in USELESS && it.isFor(kind) }.distinctBy { it.name }
    }

    /**
     * The storage from a filled form. Leaves out what is empty or as rclone does it anyway.
     *
     * @param values by option name, passwords in plain text
     */
    public fun configure(name: String, values: Map<String, String>): Storage {
        val set = optionsFor(values).mapNotNull { option ->
            val value = values[option.name].orEmpty().let { if (option.isPassword) it else it.trim() }
            when {
                value.isEmpty() || value == option.default -> null
                option.isPassword -> option.name to Obscure.obscure(value)
                // One line in the file. rclone wants the line breaks of a key like this.
                else -> option.name to value.replace("\r\n", "\n").replace("\n", "\\n")
            }
        }
        return Storage(name, mapOf("type" to type) + set)
    }

    /**
     * A storage from a file, with nothing but the options of its kind. rclone also takes settings for the whole program
     * from there (`global.…`), and some options name a program that it starts. A file must not get that far.
     */
    private fun clean(storage: Storage): Storage {
        val known = options.mapTo(mutableSetOf("type", Storage.TITLE, Storage.FORGOTTEN)) { it.name } - USELESS
        return storage.copy(options = storage.options.filterKeys { it in known })
    }

    public companion object {
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        private val SECRET =
            Regex("secret|token|pass|private|(master|api|customer)_key|key_pem|access_grant|connection_string|sas_url|authorization|headers|^key$|^2fa$")

        /** Whether an option of this name is one that nobody else should see. */
        public fun isSecret(option: String): Boolean = SECRET.containsMatchIn(option)

        public fun parse(text: String): List<Provider> = json.decodeFromString(text)

        /** What of a file from outside may be used. The rest is left out, storages that the app does not support as a whole. */
        public fun accept(config: RcloneConfig, providers: List<Provider>): RcloneConfig {
            val usable = providers.filter { it.usesCredentials }.associateBy { it.type }
            return RcloneConfig(config.storages.mapNotNull { usable[it.type]?.clean(it) })
        }

        /** Not a storage of its own, or one that nothing can be written to. */
        private val NO_TARGET = setOf(
            "local", "alias", "crypt", "cache", "chunker", "combine", "compress", "hasher", "union", "memory", "archive", "http", "doi",
        )

        /** The login asks something in between, such as a second factor, which a form cannot answer. */
        private val ASKS_BACK = setOf("iclouddrive")

        /** Files and programs of a computer, which a phone does not have. */
        private val USELESS = setOf(
            "bearer_token_command", "env_auth", "description", "key_use_agent", "pubkey_file", "key_file", "known_hosts_file", "ssh", "use_kerberos",
            "kerberos_ccache", "service_principal_file", "shared_credentials_file", "profile", "config_file", "config_profile",
        )

        private fun matches(rule: String, kind: String?): Boolean = when {
            rule.isEmpty() -> true
            rule.startsWith("!") -> kind !in rule.drop(1).split(',')
            else -> kind in rule.split(',')
        }
    }
}
