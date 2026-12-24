package io.github.chandrilan.syncline.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.state.Settings
import io.github.chandrilan.syncline.ui.parts.BackButton
import io.github.chandrilan.syncline.ui.parts.Expandable
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Heading
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.MachineText
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.PlainPage
import io.github.chandrilan.syncline.ui.parts.Segments
import io.github.chandrilan.syncline.ui.parts.SwitchRow
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.theme.Brightness

/** What Android has to allow. */
enum class Permission { Files, Notifications, Battery }

private fun icon(permission: Permission): ImageVector = when (permission) {
    Permission.Files -> Icons.Folder
    Permission.Notifications -> Icons.Bell
    Permission.Battery -> Icons.Bolt
}

@Composable
private fun name(permission: Permission) = stringResource(
    when (permission) {
        Permission.Files -> R.string.permission_files
        Permission.Notifications -> R.string.notifications
        Permission.Battery -> R.string.permission_battery
    },
)

enum class SettingsAction { SelfTest, Reliability, Export, Import, Report, About }

@Composable
fun SettingsScreen(
    settings: Settings, granted: Set<Permission>, version: String, onChange: ((Settings) -> Settings) -> Unit, onPermission: (Permission) -> Unit,
    onAction: (SettingsAction) -> Unit, onBack: () -> Unit,
) = PlainPage(stringResource(R.string.settings), bar = { BackButton(onBack, stringResource(R.string.back)) }) {
    part {
        Group(title = stringResource(R.string.appearance)) {
            Segments(
                listOf(R.string.brightness_system, R.string.brightness_light, R.string.brightness_dark).map { stringResource(it) }, Brightness.entries.indexOf(settings.brightness),
            ) { i -> onChange { it.copy(brightness = Brightness.entries[i]) } }
            SwitchRow(stringResource(R.string.system_colors), stringResource(R.string.system_colors_text), settings.systemColors) { on -> onChange { it.copy(systemColors = on) } }
            SwitchRow(stringResource(R.string.less_motion), stringResource(R.string.less_motion_text), settings.still) { on -> onChange { it.copy(still = on) } }
            SwitchRow(stringResource(R.string.vibration), stringResource(R.string.vibration_text), settings.vibrate) { on -> onChange { it.copy(vibrate = on) } }
        }
        Heading(stringResource(R.string.notifications))
        Group {
            SwitchRow(stringResource(R.string.tell_success), stringResource(R.string.tell_success_text), settings.tellSuccess) { on -> onChange { it.copy(tellSuccess = on) } }
        }
        Heading(stringResource(R.string.permissions))
        for (permission in Permission.entries) {
            val on = permission in granted
            val missing = when (permission) {
                Permission.Files -> R.string.permission_files_missing
                Permission.Notifications -> R.string.permission_notifications_missing
                Permission.Battery -> R.string.permission_battery_missing
            }
            Item(
                icon(permission), name(permission), stringResource(if (on) R.string.allowed else missing), turn = !on, trailing = if (on) Icons.Check else null, hyphens = Hyphens.Auto,
            ) { onPermission(permission) }
        }
        Heading(stringResource(R.string.trust))
        Item(Icons.Shield, stringResource(R.string.self_test), stringResource(R.string.self_test_text)) { onAction(SettingsAction.SelfTest) }
        Item(Icons.Clock, stringResource(R.string.reliability), stringResource(R.string.reliability_text)) { onAction(SettingsAction.Reliability) }
        Heading(stringResource(R.string.backup_and_help))
        Item(Icons.Drive, stringResource(R.string.export), stringResource(R.string.export_text)) { onAction(SettingsAction.Export) }
        Item(Icons.Document, stringResource(R.string.import_), stringResource(R.string.import_text)) { onAction(SettingsAction.Import) }
        Item(Icons.Alert, stringResource(R.string.report), stringResource(R.string.report_text)) { onAction(SettingsAction.Report) }
        Item(Icons.Eye, stringResource(R.string.about), stringResource(R.string.about_text, version)) { onAction(SettingsAction.About) }
    }
}

/**
 * The first start. Only the access to files is really needed to connect a storage and a folder.
 *
 * @param onLater looks at the app first, without any of it
 */
@Composable
fun WelcomeScreen(granted: Set<Permission>, onPermission: (Permission) -> Unit, onLater: () -> Unit, onNext: () -> Unit) = PlainPage(stringResource(R.string.welcome)) {
    part {
        Text(stringResource(R.string.welcome_text), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyLarge)
        for (permission in Permission.entries) {
            val on = permission in granted
            val why = when (permission) {
                Permission.Files -> R.string.permission_files_why
                Permission.Notifications -> R.string.permission_notifications_why
                Permission.Battery -> R.string.permission_battery_why
            }
            Item(
                icon(permission), name(permission), stringResource(why), turn = !on, trailing = if (on) Icons.Check else null, trailingLabel = stringResource(R.string.allowed), hyphens = Hyphens.Auto,
                onClick = if (on) null else ({ onPermission(permission) }),
            )
        }
        val ready = Permission.Files in granted
        MainButton(stringResource(R.string.welcome_next), onNext, Modifier.padding(top = 12.dp), enabled = ready)
        OtherButton(stringResource(R.string.set_up_later), onLater)
        Note(stringResource(if (ready) R.string.welcome_later else R.string.welcome_first))
    }
}

/** @param licenses names and texts */
@Composable
fun AboutScreen(version: String, rclone: String?, licenses: List<Pair<String, String>>, onCode: () -> Unit, onBack: () -> Unit) =
    Page(stringResource(R.string.about), onBack, subtitle = listOfNotNull("Syncline $version", rclone).joinToString("\n")) {
        part {
            Text(stringResource(R.string.about_origin), Modifier.padding(4.dp), style = MaterialTheme.typography.bodyMedium)
            Item(Icons.Document, stringResource(R.string.about_code), stringResource(R.string.about_code_text), onClick = onCode)
            Heading(stringResource(R.string.licenses))
        }
        for ((name, text) in licenses) part("license $name") { Expandable(name) { MachineText(text) } }
    }

/** @param text null while it is written */
@Composable
fun ReportScreen(text: String?, onShare: () -> Unit, onSave: () -> Unit, onBack: () -> Unit) =
    Page(stringResource(R.string.report), onBack, subtitle = stringResource(R.string.report_intro)) {
        part {
            Group {
                @Composable
                fun about(title: Int, body: Int) = Column(Modifier.padding(vertical = 8.dp)) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(body), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                about(R.string.report_in, R.string.report_in_text)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                about(R.string.report_redacted, R.string.report_redacted_text)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                about(R.string.report_never, R.string.report_never_text)
            }
        }
        if (text == null) part {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Note(stringResource(R.string.report_making))
        } else {
            part {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MainButton(stringResource(R.string.report_share), onShare)
                    OtherButton(stringResource(R.string.report_save), onSave)
                }
            }
            part {
                Note(stringResource(R.string.report_look))
                MachineText(text.take(MOST_SHOWN))
                if (text.length > MOST_SHOWN) Note(stringResource(R.string.report_short))
            }
        }
    }

private const val MOST_SHOWN = 20_000

/** @param isNew for a password that is chosen now, not one that opens something */
@Composable
fun PasswordDialog(title: String, text: String?, isNew: Boolean, error: String?, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    val short = isNew && password.length < SHORTEST
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (text != null) Text(text)
                OutlinedTextField(
                    password, { password = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.field_pass)) }, singleLine = true, isError = error != null,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                    supportingText = error?.let { { Text(it) } } ?: if (short) ({ Text(stringResource(R.string.export_short)) }) else null,
                )
            }
        },
        confirmButton = { TextButton({ onDone(password) }, enabled = password.isNotEmpty() && !short) { Text(stringResource(R.string.next)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val SHORTEST = 8
