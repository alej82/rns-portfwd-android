package io.areche.portfwd.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.core.content.ContextCompat
import io.areche.portfwd.BuildConfig
import io.areche.portfwd.BridgeError
import io.areche.portfwd.BridgeResult
import io.areche.portfwd.ConnectViewModel
import io.areche.portfwd.EngineEvent
import io.areche.portfwd.EngineHost
import io.areche.portfwd.ForwardConfig
import io.areche.portfwd.LocaleHelper
import io.areche.portfwd.PortfwdJson
import io.areche.portfwd.Profile
import io.areche.portfwd.R
import io.areche.portfwd.SessionViewModel
import io.areche.portfwd.StatusKind
import io.areche.portfwd.UiState
import io.areche.portfwd.UiText
import kotlinx.coroutines.launch

internal fun navigationTarget(current: String, active: Boolean): String = when {
    current == "settings" -> "settings"
    active -> "session"
    else -> "connect"
}

private val ACTIVE_STATES = setOf(
    "resolving",
    "linking",
    "stamping",
    "probing",
    "listening",
    "reconnecting",
)

@Composable
fun PortfwdRoot(
    host: EngineHost,
    connectVm: ConnectViewModel,
    sessionVm: SessionViewModel,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val ui by sessionVm.state.collectAsState()
    var screen by rememberSaveable { mutableStateOf("connect") }

    val notificationsPrefs = remember(context) {
        context.getSharedPreferences("portfwd_ui", Context.MODE_PRIVATE)
    }
    var notificationsDenied by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsDenied = !granted
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            if (!notificationsPrefs.getBoolean("asked", false)) {
                notificationsPrefs.edit().putBoolean("asked", true).apply()
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                notificationsDenied = true
            }
        }
    }

    val session = ui.snapshot.session
    val active = session.wanted || session.state in ACTIVE_STATES
    LaunchedEffect(active, session.state, ui.terminalError) {
        screen = navigationTarget(screen, active)
    }

    when (screen) {
        "session" -> SessionScreen(
            ui = ui,
            onStop = sessionVm::stop,
            onSettings = { screen = "settings" },
            onBack = onExit,
        )
        "settings" -> SettingsScreen(
            host = host,
            onBack = { screen = if (active) "session" else "connect" },
        )
        else -> ConnectScreen(
            ui = ui,
            host = host,
            vm = connectVm,
            notificationsDenied = notificationsDenied,
            onSettings = { screen = "settings" },
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun Banner(text: String, isError: Boolean = false) {
    val container = if (isError) MaterialTheme.colorScheme.errorContainer
    else MaterialTheme.colorScheme.secondaryContainer
    val contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer
    else MaterialTheme.colorScheme.onSecondaryContainer
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = contentColor),
    ) {
        Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectScreen(
    ui: UiState,
    host: EngineHost,
    vm: ConnectViewModel,
    notificationsDenied: Boolean,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    var profileMenu by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<EditorTarget?>(null) }
    var identityState by remember { mutableStateOf<IdentityDialogState?>(null) }
    val scope = rememberCoroutineScope()

    val profiles = ui.profiles
    val labels = disambiguatedLabels(profiles)
    val selectedLabel = profiles.firstOrNull { it.id == vm.selectedProfileId }
        ?.let { profile -> labels.firstOrNull { it.first.id == profile.id }?.second }
        ?: stringResource(R.string.connect_profile_empty)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = stringResource(R.string.connect_actions_settings),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.bootstrapError?.let { Banner(UiText.errorText(context, it), isError = true) }
                    ui.terminalError?.let { Banner(UiText.errorText(context, it), isError = true) }
                    if (ui.engineStarted) {
                        val transport = ui.snapshot.transport
                        if (transport.state == "unavailable" || transport.error != null) {
                            Banner(
                                UiText.s(context, R.string.error_shared_instance),
                                isError = true,
                            )
                        }
                    }
                    vm.status?.let { status ->
                        Banner(status.text, isError = status.kind == StatusKind.ERROR)
                    }
                    if (notificationsDenied) {
                        Banner(UiText.s(context, R.string.session_background_notifications_denied))
                    }
                }
            }

            item {
                SectionCard(title = stringResource(R.string.ui_profile_section)) {
                    if (profiles.isEmpty()) {
                        Text(
                            stringResource(R.string.connect_profile_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Box(Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { profileMenu = true },
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    selectedLabel,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = profileMenu,
                                onDismissRequest = { profileMenu = false },
                            ) {
                                for ((profile, label) in labels) {
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            profileMenu = false
                                            vm.selectProfile(profile.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = vm.label,
                        onValueChange = vm::setLabel,
                        label = { Text(stringResource(R.string.connect_profile_label_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = vm::saveProfile,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        ) {
                            Text(stringResource(R.string.connect_profile_save), maxLines = 2)
                        }
                        OutlinedButton(
                            onClick = vm::deleteProfile,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        ) {
                            Text(stringResource(R.string.connect_profile_delete), maxLines = 2)
                        }
                        OutlinedButton(
                            onClick = vm::newProfile,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        ) {
                            Text(stringResource(R.string.connect_profile_new), maxLines = 2)
                        }
                    }
                }
            }

            item {
                SectionCard(title = stringResource(R.string.ui_server_section)) {
                    OutlinedTextField(
                        value = vm.hash,
                        onValueChange = vm::setHash,
                        label = { Text(stringResource(R.string.connect_hash_label)) },
                        placeholder = { Text(stringResource(R.string.connect_hash_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = vm.listPassword,
                        onValueChange = vm::setListPassword,
                        label = { Text(stringResource(R.string.connect_list_password_label)) },
                        placeholder = { Text(stringResource(R.string.connect_list_password_hint)) },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.VisibilityOff
                                    else Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        if (showPassword) R.string.ui_hide_password
                                        else R.string.ui_show_password
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item {
                SectionCard(title = stringResource(R.string.ui_identity_section)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.connect_identity_label),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                stringResource(R.string.connect_identity_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = vm.identify,
                            onCheckedChange = vm::setIdentify,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            identityState = IdentityDialogState(loading = true)
                            scope.launch {
                                val result = vm.identityHash()
                                identityState = if (result.ok && result.hash != null) {
                                    IdentityDialogState(hash = result.hash)
                                } else {
                                    IdentityDialogState(
                                        error = UiText.errorText(context, result.error),
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.connect_identity_show))
                    }
                }
            }

            item {
                SectionCard(title = stringResource(R.string.ui_stamp_section)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val modes = listOf("auto", "off", "cost")
                        modes.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = vm.stampMode == mode,
                                onClick = { vm.setStampMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                                label = {
                                    Text(
                                        stringResource(
                                            when (mode) {
                                                "auto" -> R.string.connect_stamp_mode_auto
                                                "off" -> R.string.connect_stamp_mode_off
                                                else -> R.string.connect_stamp_mode_cost
                                            }
                                        ),
                                        maxLines = 2,
                                    )
                                },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = vm.stampCost,
                        onValueChange = vm::setStampCost,
                        enabled = vm.stampMode == "cost",
                        label = {
                            Text(stringResource(R.string.connect_stamp_cost, "16"))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.connect_stamp_hint, "16"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                SectionCard(title = stringResource(R.string.connect_forwards_title)) {
                    if (vm.forwards.isEmpty()) {
                        Text(
                            stringResource(R.string.connect_forwards_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        vm.forwards.forEachIndexed { index, forward ->
                            val portText = if (forward.local_port == 0) {
                                stringResource(R.string.session_forward_ephemeral)
                            } else {
                                forward.local_port.toString()
                            }
                            val summary = buildString {
                                append(forward.name)
                                append(" · ")
                                append(portText)
                                append(" · ")
                                append(forward.protocol.uppercase())
                                if (forward.password == null) {
                                    append(" · ")
                                    append(context.getString(R.string.connect_forwards_public))
                                }
                            }
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        summary,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    IconButton(
                                        onClick = { vm.probeForward(index) },
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.PlayArrow,
                                            contentDescription = stringResource(R.string.connect_forwards_test),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            editorTarget = EditorTarget(
                                                index = index,
                                                config = forward,
                                                public = forward.password == null,
                                            )
                                        },
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = stringResource(R.string.connect_forwards_edit),
                                        )
                                    }
                                    IconButton(
                                        onClick = { vm.removeForward(index) },
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.connect_forwards_remove),
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { editorTarget = EditorTarget(index = null, config = null, public = false) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.connect_forwards_add))
                    }
                    val duplicates = duplicateNames(vm.forwards)
                    if (duplicates.isNotEmpty()) {
                        Banner(
                            stringResource(
                                R.string.connect_forwards_duplicate_service,
                                duplicates.joinToString(", "),
                            )
                        )
                    }
                }
            }

            item {
                Text(
                    stringResource(R.string.connect_password_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = vm::connect,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.connect_actions_connect))
                        }
                        OutlinedButton(
                            onClick = vm::cancelConnection,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.connect_actions_cancel))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = vm::listServices,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.connect_actions_list), maxLines = 2)
                        }
                        OutlinedButton(
                            onClick = onSettings,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.connect_actions_settings))
                        }
                    }
                }
            }
        }
    }

    editorTarget?.let { target ->
        ForwardEditorSheet(
            target = target,
            vm = vm,
            onDismiss = { editorTarget = null },
            onSave = { index, value ->
                vm.saveForward(index, value)
                editorTarget = null
            },
        )
    }

    if (ui.listing || ui.listResult != null) {
        ServiceListSheet(
            ui = ui,
            host = host,
            onPick = { service ->
                host.dismissListResult()
                editorTarget = EditorTarget(
                    index = null,
                    config = ForwardConfig(
                        name = service.name,
                        local_port = 0,
                        protocol = service.protocol.lowercase(),
                        password = null,
                    ),
                    public = service.auth != true,
                )
            },
            onDismiss = { host.dismissListResult() },
        )
    }

    if (ui.probing || ui.probeResult != null) {
        ProbeDialog(ui = ui, host = host)
    }

    identityState?.let { state ->
        IdentityDialog(
            state = state,
            onCopy = { hash -> identityState = state.copy(hash = hash, copied = true) },
            onDismiss = { identityState = null },
        )
    }
}

private data class EditorTarget(
    val index: Int?,
    val config: ForwardConfig?,
    val public: Boolean,
)

private data class IdentityDialogState(
    val loading: Boolean = false,
    val hash: String? = null,
    val error: String? = null,
    val copied: Boolean = false,
)

private fun disambiguatedLabels(profiles: List<Profile>): List<Pair<Profile, String>> {
    val counts = profiles.groupingBy { it.label }.eachCount()
    return profiles.map { profile ->
        val label = if ((counts[profile.label] ?: 0) > 1) {
            "${profile.label} · ${profile.hash.take(8)}"
        } else {
            profile.label
        }
        profile to label
    }
}

private fun duplicateNames(forwards: List<ForwardConfig>): List<String> {
    val counts = forwards.groupingBy { it.name.trim() }.eachCount()
    return counts.filter { it.value > 1 }.keys.sorted()
}

@Composable
private fun IdentityDialog(
    state: IdentityDialogState,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.connect_identity_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.loading) {
                    CircularProgressIndicator()
                } else if (state.error != null) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                } else if (state.hash != null) {
                    Text(stringResource(R.string.connect_identity_hash_label))
                    SelectionContainer {
                        Text(
                            state.hash,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    if (state.copied) {
                        Text(
                            stringResource(R.string.connect_identity_copied),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        stringResource(R.string.connect_identity_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (state.hash != null) {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(state.hash))
                    onCopy(state.hash)
                }) {
                    Text(stringResource(R.string.connect_identity_copy))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForwardEditorSheet(
    target: EditorTarget,
    vm: ConnectViewModel,
    onDismiss: () -> Unit,
    onSave: (Int?, ForwardConfig) -> Unit,
) {
    val context = LocalContext.current
    val existing = target.config
    val isEdit = target.index != null
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var port by remember {
        mutableStateOf(if (isEdit) existing?.local_port?.toString() ?: "" else "")
    }
    var protocol by remember { mutableStateOf(existing?.protocol?.lowercase() ?: "tcp") }
    var public by remember { mutableStateOf(target.public) }
    var password by remember { mutableStateOf(if (target.public) "" else existing?.password ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp)
                .imePadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (!isEdit) stringResource(R.string.editor_title_add)
                else stringResource(R.string.editor_title_edit),
                style = MaterialTheme.typography.titleLarge,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.editor_service)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = port,
                onValueChange = { port = it },
                label = { Text(stringResource(R.string.editor_port)) },
                placeholder = { Text(stringResource(R.string.editor_port_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.editor_protocol))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("tcp", "udp").forEachIndexed { index, value ->
                    SegmentedButton(
                        selected = protocol == value,
                        onClick = { protocol = value },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                        label = { Text(value.uppercase()) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.editor_public),
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = public, onCheckedChange = { public = it })
            }
            if (public) {
                Text(
                    stringResource(R.string.editor_public_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.editor_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        saving = true
                        error = null
                        scope.launch {
                            val result = vm.validateForward(
                                name,
                                port,
                                protocol,
                                public,
                                password,
                                target.index,
                            )
                            saving = false
                            if (result.ok && result.forward != null) {
                                onSave(target.index, result.forward)
                            } else {
                                error = UiText.forwardEditorError(
                                    context,
                                    result.error ?: BridgeError(),
                                )
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_save))
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServiceListSheet(
    ui: UiState,
    host: EngineHost,
    onPick: (io.areche.portfwd.ServiceInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.discovery_list_title),
                style = MaterialTheme.typography.titleLarge,
            )
            val result = ui.listResult
            if (ui.listing && result == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.connect_actions_list) + "…")
                }
            } else if (result != null) {
                if (result.ok == true) {
                    val services = result.services ?: emptyList()
                    if (services.isEmpty()) {
                        Text(stringResource(R.string.discovery_list_empty))
                    } else {
                        Text(
                            stringResource(R.string.discovery_list_tap),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            services.forEach { service ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { onPick(service) },
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ),
                                ) {
                                    Text(
                                        stringResource(
                                            R.string.discovery_metadata,
                                            service.name,
                                            service.protocol.uppercase(),
                                            UiText.authLabel(context, service.auth),
                                        ),
                                        Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val code = result.error_code
                    val message = when (code) {
                        "list_disabled" -> stringResource(R.string.discovery_list_disabled)
                        "auth" -> stringResource(R.string.discovery_list_auth)
                        else -> UiText.errorText(context, code)
                    }
                    Text(message, color = MaterialTheme.colorScheme.error)
                }
            }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.common_close))
            }
        }
    }
}

@Composable
private fun ProbeDialog(ui: UiState, host: EngineHost) {
    val context = LocalContext.current
    val result = ui.probeResult
    val text = when {
        ui.probing && result == null -> stringResource(R.string.connect_forwards_test) + "…"
        result == null -> ""
        result.ok == true -> {
            val service = result.service
            stringResource(
                R.string.discovery_probe_ok,
                service?.name ?: "",
                (service?.protocol ?: "tcp").uppercase(),
                UiText.authLabel(context, service?.auth),
            )
        }
        result.error_code == "auth" -> stringResource(R.string.discovery_probe_fail)
        result.error_code == "no_path" -> stringResource(R.string.discovery_probe_no_path)
        result.error_code == "stamp_unsupported" -> UiText.errorText(context, "stamp_unsupported")
        else -> stringResource(R.string.discovery_probe_link_failed)
    }
    AlertDialog(
        onDismissRequest = { host.dismissProbeResult() },
        title = { Text(stringResource(R.string.discovery_probe_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ui.probing && result == null) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                }
                Text(text)
            }
        },
        confirmButton = {
            TextButton(onClick = { host.dismissProbeResult() }) {
                Text(stringResource(R.string.common_close))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionScreen(
    ui: UiState,
    onStop: () -> Unit,
    onSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    val snapshot = ui.snapshot
    val session = snapshot.session
    val forwards = snapshot.forwards.ifEmpty { session.forwards }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.session_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onStop) {
                        Text(
                            stringResource(R.string.session_stop),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    IconButton(onClick = onSettings) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = stringResource(R.string.connect_actions_settings),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (ui.serviceUnavailable) {
                item {
                    Banner(
                        stringResource(R.string.session_background_unavailable, "unknown"),
                    )
                }
            }
            item {
                SectionCard(title = stringResource(R.string.session_title)) {
                    Text(
                        UiText.stateText(context, session.state, session.stamp_cost),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        stringResource(
                            if (session.link) R.string.session_link_active
                            else R.string.session_link_inactive
                        ),
                    )
                    val transport = snapshot.transport
                    if (transport.shared_instance) {
                        Text(
                            stringResource(R.string.session_transport, transport.port),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Text(
                            stringResource(R.string.session_transport_unavailable),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    session.retry_in?.let { retryIn ->
                        Text(
                            stringResource(
                                R.string.session_retry,
                                session.retry_attempt,
                                retryIn.toInt(),
                            ),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.session_forwards_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            itemsIndexed(forwards) { _, forward ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val portText = forward.actual_port?.toString()
                            ?: stringResource(R.string.session_forward_ephemeral)
                        val title = buildString {
                            append(forward.name)
                            append(" · ")
                            append(portText)
                            append(" · ")
                            append(forward.protocol.uppercase())
                            if (forward.public) {
                                append(" · ")
                                append(context.getString(R.string.connect_forwards_public))
                            }
                        }
                        Text(title, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${context.getString(R.string.session_forward_streams)}: ${forward.streams} · " +
                                "${context.getString(R.string.session_forward_bytes)}: " +
                                "${forward.bytes_in} / ${forward.bytes_out}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (forward.degraded) {
                            Text(
                                stringResource(R.string.session_forward_ipv6_degraded),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    stringResource(
                        R.string.session_counters,
                        snapshot.counters.streams,
                        snapshot.counters.connections,
                        snapshot.counters.bytes_in,
                        snapshot.counters.bytes_out,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                SectionCard(title = stringResource(R.string.session_log_title)) {
                    if (ui.logEvents.isEmpty()) {
                        Text(
                            stringResource(R.string.session_log_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (event in ui.logEvents) {
                                UiText.eventLine(context, event)?.let { line ->
                                    Text(
                                        line,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = onStop,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.session_stop))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(host: EngineHost, onBack: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    var selected by remember { mutableStateOf(LocaleHelper.preference()) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.settings_language),
                style = MaterialTheme.typography.titleMedium,
            )
            for (code in listOf("system", "es", "en")) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selected = code
                            LocaleHelper.setPreference(code)
                            host.refreshLocalization()
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected == code,
                        onClick = {
                            selected = code
                            LocaleHelper.setPreference(code)
                            host.refreshLocalization()
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            when (code) {
                                "system" -> R.string.settings_language_system
                                "es" -> R.string.settings_language_es
                                else -> R.string.settings_language_en
                            }
                        ),
                    )
                }
            }
            HorizontalDivider()
            Text(
                stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.settings_license),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.settings_password_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_back))
            }
        }
    }
}
