package io.github.chandrilan.syncline.ui.storage

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.state.StorageForm
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.SwitchRow
import io.github.chandrilan.syncline.ui.parts.explain
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.reasonTitle

/** How far a new login is. */
sealed interface Connecting {
    data object Idle : Connecting
    data object Searching : Connecting

    /** The browser is open. */
    data object Browser : Connecting
    data object Testing : Connecting
    data object NoNextcloud : Connecting
    data object NoBrowser : Connecting
    data class Failed(val reason: Reason, val message: String? = null) : Connecting

    /** @property name of the storage that is ready */
    data class Done(val name: String) : Connecting
}

/** @param onLater null if this is not part of the first setup */
@Composable
fun NextcloudScreen(address: String, state: Connecting, onAddress: (String) -> Unit, onBack: () -> Unit, onLater: (() -> Unit)? = null, onStart: () -> Unit) =
    Page(stringResource(R.string.connect_title, "Nextcloud"), onBack, subtitle = stringResource(R.string.connect_nextcloud_text)) {
        val ready = address.isNotBlank() && !isBusy(state)
        part {
            Group {
                OutlinedTextField(
                    address, onAddress, Modifier.fillMaxWidth().padding(vertical = 6.dp), label = { Text(stringResource(R.string.connect_address)) }, singleLine = true,
                    placeholder = { Text("cloud.example.org") }, shape = MaterialTheme.shapes.small, keyboardOptions = ADDRESS.copy(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (ready) onStart() }), enabled = state != Connecting.Testing,
                )
            }
        }
        part { StateOf(state) }
        part {
            val text = if (state == Connecting.Browser) R.string.connect_browser_again else R.string.connect_browser
            MainButton(stringResource(text), onStart, enabled = ready)
            if (onLater != null) OtherButton(stringResource(R.string.set_up_later), onLater)
            Note(stringResource(R.string.connect_home_network))
            Note(stringResource(R.string.connect_encrypted))
        }
    }

private fun isBusy(state: Connecting) = state == Connecting.Searching || state == Connecting.Testing

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StateOf(state: Connecting) {
    @Composable
    fun failed(text: String) = Group(title = stringResource(R.string.connect_failed)) { Text(text, style = MaterialTheme.typography.bodyMedium) }
    when (state) {
        Connecting.Idle, is Connecting.Done -> Unit
        Connecting.Searching, Connecting.Browser, Connecting.Testing -> {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            val text = when (state) {
                Connecting.Searching -> R.string.connect_searching
                Connecting.Browser -> R.string.connect_browser_waiting
                else -> R.string.connect_testing
            }
            Note(stringResource(text))
        }
        Connecting.NoNextcloud -> failed(stringResource(R.string.connect_no_nextcloud))
        Connecting.NoBrowser -> failed(stringResource(R.string.connect_no_browser))
        is Connecting.Failed -> Group(title = stringResource(if (state.reason == Reason.LoginRejected) R.string.connect_failed else reasonTitle(state.reason))) {
            val text = if (state.reason == Reason.LoginRejected) stringResource(R.string.connect_wrong_login) else state.message ?: explain(state.reason, null, null)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * The login of any other storage.
 *
 * @param values by the names that rclone gives the options
 * @param otherAccount whether the form replaces a login and now leads somewhere else
 */
@Composable
fun FormScreen(
    provider: Provider, values: Map<String, String>, state: Connecting, otherAccount: Boolean, onChange: (Map<String, String>) -> Unit, onBack: () -> Unit, onConnect: () -> Unit,
) {
    var showMore by rememberSaveable { mutableStateOf(false) }
    val fields = remember(provider, values) { StorageForm.fields(provider, values) }
    val set: (String, String) -> Unit = { name, value -> onChange(values + (name to value)) }
    val subtitle = when (provider.type) {
        "webdav" -> R.string.provider_webdav_text
        "sftp" -> R.string.provider_sftp_text
        "smb" -> R.string.provider_smb_text
        "s3" -> R.string.provider_s3_text
        else -> R.string.connect_untested_text
    }
    Page(stringResource(R.string.connect_title, providerName(provider)), onBack, subtitle = stringResource(subtitle)) {
        part {
            Group { for (option in fields.main) Field(option, values, set) }
            if (StorageForm.isUnprotected(provider.type, values)) Note(stringResource(R.string.connect_plain_http))
        }
        if (fields.advanced.isNotEmpty()) {
            part { Item(Icons.Settings, stringResource(R.string.advanced), null, trailing = if (showMore) Icons.Up else Icons.Expand) { showMore = !showMore } }
            if (showMore) for (option in fields.advanced) part("field ${option.name}") { Field(option, values, set) }
        }
        part {
            StateOf(state)
            if (otherAccount) Note(stringResource(R.string.connect_other_account))
            MainButton(stringResource(R.string.connect_test), onConnect, enabled = !isBusy(state) && StorageForm.isReady(provider, values))
            Note(stringResource(R.string.connect_encrypted))
        }
    }
}

private val ADDRESS = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Field(option: Provider.Option, values: Map<String, String>, set: (String, String) -> Unit) {
    val value = values[option.name].orEmpty()
    val known = known(option.name)
    val label = if (known != null) stringResource(known) else option.name.replace('_', ' ').replaceFirstChar { it.uppercase() }
    // rclone only explains itself in English.
    val help = if (known != null) null else option.title
    val examples = remember(option, values["provider"]) { option.examplesFor(values["provider"]) }
    val support: (@Composable () -> Unit)? = when {
        option.required && value.isEmpty() -> ({ Text(stringResource(R.string.field_required)) })
        help != null -> ({ Text(help) })
        else -> null
    }
    // For password managers.
    val login = if (option.isPassword) ContentType.Password else if (option.name == "user" || option.name == "username") ContentType.Username else null
    val modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).then(if (login == null) Modifier else Modifier.semantics { contentType = login })
    val shape = MaterialTheme.shapes.small
    val placeholder: @Composable () -> Unit = { Text(option.default) }
    when {
        option.type == "bool" -> SwitchRow(label, help, checked = value.ifEmpty { option.default } == "true") { set(option.name, it.toString()) }
        option.name == "key_pem" -> {
            val context = LocalContext.current
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) context.contentResolver.openInputStream(uri)?.use { set(option.name, it.readNBytes(MAX_KEY).toString(Charsets.UTF_8).trim()) }
            }
            OutlinedTextField(
                value, { set(option.name, it) }, modifier, label = { Text(label) }, minLines = 3, maxLines = 6, shape = shape,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            )
            OtherButton(stringResource(R.string.field_choose_file), { pick.launch(arrayOf("*/*")) })
        }
        option.isSecret -> {
            var shown by remember { mutableStateOf(false) }
            OutlinedTextField(
                value, { set(option.name, it) }, modifier, label = { Text(label) }, singleLine = true, supportingText = support, shape = shape,
                visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                trailingIcon = { IconButton({ shown = !shown }) { Icon(Icons.Eye, stringResource(if (shown) R.string.field_hide else R.string.field_show)) } },
            )
        }
        examples.isNotEmpty() -> {
            var open by remember { mutableStateOf(false) }
            val shown = if (option.exclusive) examples.firstOrNull { it.value == value }?.let { it.help.lineSequence().first().ifEmpty { it.value } } ?: value else value
            ExposedDropdownMenuBox(open, { open = it }, modifier) {
                OutlinedTextField(
                    shown, { set(option.name, it) },
                    Modifier.fillMaxWidth().menuAnchor(if (option.exclusive) ExposedDropdownMenuAnchorType.PrimaryNotEditable else ExposedDropdownMenuAnchorType.PrimaryEditable),
                    readOnly = option.exclusive, label = { Text(label) }, singleLine = true, supportingText = support, shape = shape,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, keyboardOptions = ADDRESS,
                )
                DropdownMenu(open, { open = false }, Modifier.exposedDropdownSize()) {
                    for (example in examples) DropdownMenuItem(
                        text = { Text(listOf(example.help.lineSequence().first(), example.value).filter { it.isNotEmpty() }.distinct().joinToString("\n")) },
                        onClick = { open = false; set(option.name, example.value) },
                    )
                }
            }
        }
        else -> OutlinedTextField(
            value, { set(option.name, it) }, modifier, label = { Text(label) }, singleLine = true, supportingText = support, shape = shape, placeholder = placeholder,
            keyboardOptions = if (option.type == "int") KeyboardOptions(keyboardType = KeyboardType.Number) else ADDRESS,
        )
    }
}

private const val MAX_KEY = 100_000

/** The options that most people meet, translated. */
private fun known(name: String): Int? = when (name) {
    "url" -> R.string.field_url
    "host" -> R.string.field_host
    "user", "username" -> R.string.field_user
    "pass", "password" -> R.string.field_pass
    "bearer_token" -> R.string.field_bearer_token
    "port" -> R.string.field_port
    "key_pem" -> R.string.field_key_pem
    "key_file_pass" -> R.string.field_key_pass
    "domain" -> R.string.field_domain
    "provider" -> R.string.field_provider
    "endpoint" -> R.string.field_endpoint
    "access_key_id" -> R.string.field_access_key
    "secret_access_key" -> R.string.field_secret_key
    "region" -> R.string.field_region
    "host_keys" -> R.string.field_host_keys
    "storage_class" -> R.string.field_storage_class
    "vendor" -> R.string.field_vendor
    else -> null
}
