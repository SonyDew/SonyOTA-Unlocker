package de.sonydev.otaunlocker

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.materialkolor.dynamicColorScheme
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val model by viewModels<MainModel>()
    override fun attachBaseContext(base: Context) {
        val choice = base.getSharedPreferences("appearance", MODE_PRIVATE).getString("language", "")
        val localized = if (choice.isNullOrEmpty()) base else {
            val config = Configuration(base.resources.configuration)
            config.setLocale(Locale.forLanguageTag(choice))
            base.createConfigurationContext(config)
        }
        super.attachBaseContext(localized)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = findViewById<android.view.View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val state = model.state.value
                if (state.info == null && state.busy) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        setContent {
            SideEffect {
                val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            val colors = lightColorScheme(primary = Color(0xFF075C52), onPrimary = Color.White,
                surface = Color(0xFFF8FBFC), background = Color.White)
            MaterialTheme(colorScheme = colors) {
                Unlocker(model,
                    updates = ::openUpdater,
                    language = { tag ->
                        getSharedPreferences("appearance", MODE_PRIVATE).edit { putString("language", tag) }
                        recreate()
                    },
                    link = { open(Intent(Intent.ACTION_VIEW, it.toUri())) })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    private fun open(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun openUpdater() {
        if (open(Intent("miui.intent.action.CHECK_UPDATE").setPackage("com.android.updater"))) return
        if (!open(Intent().setClassName("com.android.updater", "com.android.updater.UpdateActivity"))) {
            if (open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))) {
                android.widget.Toast.makeText(this, R.string.open_hyperos, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
}

private enum class Confirm { Unlock, Restore, Reboot, RootInfo, Language }

@Composable
private fun Unlocker(
    model: MainModel, updates: () -> Unit,
    language: (String) -> Unit, link: (String) -> Unit
) {
    val state by model.state.collectAsStateWithLifecycle()
    var about by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf<Confirm?>(null) }
    var tools by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::export)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::import) }
    BackHandler(about) { about = false }
    val detection = state.info?.detection
    val status = detection?.status ?: LockStatus.Unknown
    val accent by animateColorAsState(if (status == LockStatus.Locked) {
        Color(0xFF8A4617)
    } else MaterialTheme.colorScheme.primary, label = "status")
    val badgeAccent by animateColorAsState(when (status) {
        LockStatus.Locked -> detection?.operator?.brandColor ?: accent
        LockStatus.Unlocked -> XIAOMI_DEFAULT.brandColor
        LockStatus.Unknown -> Color.Gray
    }, animationSpec = tween(400), label = "carrier color")
    val carrierScheme = remember(badgeAccent) {
        dynamicColorScheme(seedColor = badgeAccent, isDark = false)
    }
    MaterialTheme(colorScheme = carrierScheme) {
        CompositionLocalProvider(LocalContentColor provides carrierScheme.onBackground) {
            Box(Modifier.fillMaxSize().background(carrierScheme.background)) {
                Column(Modifier.align(Alignment.TopCenter).widthIn(max = 610.dp).fillMaxHeight().safeDrawingPadding()) {
                    if (about) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { about = false }) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
                            }
                            Text(stringResource(R.string.about), style = MaterialTheme.typography.titleLarge)
                        }
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            AboutScreen(link, { confirm = Confirm.Language })
                        }
                    } else {
                        MaterialTheme(colorScheme = carrierScheme) {
                            CompositionLocalProvider(LocalContentColor provides carrierScheme.onBackground) {
                                BoxWithConstraints(Modifier.fillMaxSize().padding(24.dp)) {
                                    val panelLimit = maxHeight * 0.53f
                                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Spacer(Modifier.height(32.dp))
                                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                                horizontalAlignment = Alignment.CenterHorizontally) {
                                                CarrierLogoBadge(detection, badgeAccent)
                                                Spacer(Modifier.height(32.dp))
                                                Text(stringResource(status.label()),
                                                    textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineLarge,
                                                    fontWeight = FontWeight.ExtraBold)
                                                Spacer(Modifier.height(8.dp))
                                                val subtitle = when (status) {
                                                    LockStatus.Locked -> stringResource(R.string.operator_updates,
                                                        detection?.operator?.displayName ?: detection?.code ?: stringResource(R.string.unknown_operator))
                                                    LockStatus.Unlocked -> stringResource(R.string.standard_hyperos)
                                                    LockStatus.Unknown -> stringResource(R.string.unknown_body)
                                                }
                                                Text(subtitle, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
                                            }
                                        }
                                        PropertiesPanel(details, panelLimit, { details = !details }) {
                                            detection?.properties?.forEach { (property, value) -> PropertyRow(property.key, value) }
                                        }
                                        Spacer(Modifier.height(16.dp))
                                        if (state.busy && !tools) {
                                            LinearProgressIndicator(Modifier.fillMaxWidth())
                                            state.stage?.let { Text(stringResource(it.label())) }
                                        }
                                    }
                                    Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.End) {
                                        IconButton(onClick = { tools = true }) {
                                            Icon(Icons.Outlined.Tune, stringResource(R.string.ota_tools))
                                        }
                                        IconButton(onClick = { about = true }) {
                                            Icon(Icons.Outlined.Info, stringResource(R.string.about))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (tools) {
                Dialog(onDismissRequest = { tools = false }) {
                    Surface(shape = RoundedCornerShape(24.dp)) {
                        Column(Modifier.fillMaxWidth().heightIn(max = 630.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.ota_tools), style = MaterialTheme.typography.titleLarge)
                            if (status == LockStatus.Unlocked && state.root == RootStatus.Missing) {
                                Text(stringResource(R.string.root_no_longer_needed))
                            }
                            if (state.persistence != Persistence.None) {
                                Text(stringResource(if (state.persistence == Persistence.Verified) R.string.persistence_verified else R.string.persistence_pending))
                            }
                            if (status == LockStatus.Locked) {
                                if (state.root != RootStatus.Available) {
                                    Text(stringResource(if (state.root == RootStatus.Denied) R.string.root_denied else R.string.root_required), fontWeight = FontWeight.Bold)
                                    Text(stringResource(if (state.root == RootStatus.Denied) R.string.root_denied_body else R.string.root_required_body))
                                }
                                Button(onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    tools = false
                                    confirm = Confirm.Unlock
                                }, enabled = !state.busy && state.root == RootStatus.Available, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                                    Text(stringResource(R.string.unlock))
                                }
                                if (state.root == RootStatus.Available) Text(stringResource(R.string.requires_root))
                                else Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    TextButton(enabled = !state.busy, onClick = model::checkRoot) { Text(stringResource(R.string.check_root)) }
                                    IconButton(onClick = { tools = false; confirm = Confirm.RootInfo }) { Icon(Icons.Outlined.Info, stringResource(R.string.root_requirements)) }
                                }
                            } else if (status == LockStatus.Unlocked) {
                                Button(enabled = !state.busy, onClick = updates, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                                    Text(stringResource(R.string.check_updates))
                                }
                            }
                            val stage = state.stage
                            if (state.busy) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (stage != null) Text(stringResource(stage.label()))
                            }
                            if (detection?.compatibility == Compatibility.Experimental) {
                                Text(stringResource(R.string.experimental), fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.experimental_body), style = MaterialTheme.typography.bodySmall)
                            }

                            GlassPanel {
                                Text(stringResource(R.string.backup_heading), style = MaterialTheme.typography.titleMedium)
                                val compatibleBackup = state.backup?.let { backup -> state.info?.device?.let(backup::matches) } == true
                                if (state.backup != null && !compatibleBackup) Text(stringResource(R.string.backup_invalid))
                                if (state.backup?.result in setOf(BackupResult.Prepared, BackupResult.RecoveryRequired)) {
                                    Text(stringResource(R.string.operation_interrupted), color = MaterialTheme.colorScheme.error)
                                }
                                OutlinedButton(enabled = compatibleBackup && !state.busy && state.root == RootStatus.Available,
                                    onClick = { tools = false; confirm = Confirm.Restore }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.restore)) }
                                if (compatibleBackup && state.root != RootStatus.Available && status != LockStatus.Locked) {
                                    TextButton(enabled = !state.busy, onClick = model::checkRoot) { Text(stringResource(R.string.check_root)) }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(enabled = state.backup != null && !state.busy,
                                        onClick = { export.launch("SonyOTA-backup.json") }) { Text(stringResource(R.string.export_backup)) }
                                    TextButton(enabled = !state.busy,
                                        onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                                        Text(stringResource(R.string.import_backup))
                                    }
                                }
                            }

                            state.notice?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                            TextButton(onClick = { tools = false }) { Text(stringResource(R.string.done)) }
                        }
                    }
                }
            }
            when (confirm) {
                Confirm.Language -> ChoiceDialog(R.string.language,
                    listOf(stringResource(R.string.system_default), "English", "Deutsch", "Русский", "Українська"), { confirm = null }) {
                    confirm = null
                    language(listOf("", "en", "de", "ru", "uk")[it])
                }
                Confirm.RootInfo -> AlertDialog(onDismissRequest = { confirm = null },
                    title = { Text(stringResource(R.string.root_requirements)) },
                    text = { Text(stringResource(R.string.root_explained)) },
                    confirmButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.done)) } })
                Confirm.Unlock, Confirm.Restore, Confirm.Reboot -> {
                    val action = confirm
                    AlertDialog(onDismissRequest = { confirm = null },
                        title = { Text(stringResource(when (action) {
                            Confirm.Unlock -> R.string.unlock
                            Confirm.Restore -> R.string.restore
                            else -> R.string.reboot_verify
                        })) },
                        text = { Text(stringResource(when (action) {
                            Confirm.Unlock -> R.string.confirm_unlock
                            Confirm.Restore -> R.string.confirm_restore
                            else -> R.string.confirm_reboot
                        })) },
                        confirmButton = {
                            Button(onClick = {
                                confirm = null
                                if (action == Confirm.Reboot) model.reboot(true) else model.configure(action == Confirm.Restore, true)
                            }) { Text(stringResource(R.string.confirm)) }
                        },
                        dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } })
                }
                null -> Unit
            }
            if (!state.busy && confirm == null) state.result?.let { result ->
                val success = result.outcome == Outcome.Success
                val unlockSuccess = success && !state.didRestore
                val title = when {
                    unlockSuccess -> R.string.success_unlock
                    success -> R.string.success_restore
                    result.outcome == Outcome.Partial -> R.string.partial
                    else -> R.string.failed
                }
                LaunchedEffect(result) {
                    if (success) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                AlertDialog(onDismissRequest = model::dismissResult, title = { Text(stringResource(title)) },
                    icon = {
                        Icon(if (success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null,
                            Modifier.size(52.dp), tint = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(if (success) stringResource(if (unlockSuccess) R.string.success_body else R.string.restore_body)
                                else stringResource(R.string.error_step, stringResource(result.stage.label()).removeSuffix("…")))
                            if (result.detail.isNotBlank()) {
                                val access = RootStatus.entries.firstOrNull { it.name == result.detail }
                                Text(if (access != null) stringResource(access.label()) else result.detail)
                            }
                            if (result.updaterWarning) Text(stringResource(R.string.updater_warning))
                        }
                    },
                    confirmButton = { TextButton(onClick = model::dismissResult) { Text(stringResource(R.string.done)) } },
                    dismissButton = if (unlockSuccess) ({
                        Column {
                            TextButton(onClick = { model.dismissResult(); confirm = Confirm.Reboot }) { Text(stringResource(R.string.reboot_verify)) }
                            TextButton(onClick = { model.dismissResult(); updates() }) { Text(stringResource(R.string.check_updates)) }
                        }
                    }) else null)
            }
        }
    }
}

@Composable
private fun GlassPanel(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    val color = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(
        listOf(color.surface.copy(alpha = 0.95f), color.surface.copy(alpha = 0.72f))))
        .border(1.dp, Brush.linearGradient(listOf(color.onSurface.copy(alpha = 0.13f), color.onSurface.copy(alpha = 0.025f))), shape)
        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

private const val REPOSITORY_URL = "https://github.com/SonyDew/SonyOTA-Unlocker"

@Composable
private fun AboutScreen(link: (String) -> Unit, language: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.mark), stringResource(R.string.sonydev), Modifier.size(72.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.version), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.credits_body), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
    Column(Modifier.fillMaxWidth()) {
        AboutLink(R.string.github) { link(REPOSITORY_URL) }
        AboutLink(R.string.report_issue) { link("$REPOSITORY_URL/issues/new") }
        AboutLink(R.string.language, language)
        AboutLink(R.string.donate) { link("https://send.monobank.ua/jar/9mmVEQzmpL") }
    }
}

@Composable
private fun AboutLink(label: Int, click: () -> Unit) {
    TextButton(onClick = click, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(label), Modifier.weight(1f))
        Icon(Icons.Outlined.ChevronRight, null)
    }
}

@Composable
private fun ChoiceDialog(title: Int, options: List<String>, close: () -> Unit, select: (Int) -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(title)) },
        text = { Column { options.forEachIndexed { index, name ->
            TextButton(onClick = { select(index) }, modifier = Modifier.fillMaxWidth()) { Text(name) }
        } } },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}

private fun LockStatus.label() = when (this) {
    LockStatus.Locked -> R.string.locked; LockStatus.Unlocked -> R.string.unlocked; LockStatus.Unknown -> R.string.unknown
}
private fun LockStatus.description() = when (this) {
    LockStatus.Locked -> R.string.locked_body; LockStatus.Unlocked -> R.string.unlocked_body; LockStatus.Unknown -> R.string.unknown_body
}
private fun RootStatus.label() = when (this) {
    RootStatus.Available -> R.string.root_available; RootStatus.Missing -> R.string.root_missing
    RootStatus.Denied -> R.string.root_denied; RootStatus.Unknown -> R.string.root_unknown; RootStatus.TimedOut -> R.string.root_timeout
}
private fun Stage.label() = when (this) {
    Stage.Compatibility -> R.string.stage_compatibility; Stage.Root -> R.string.stage_root
    Stage.Read -> R.string.stage_read; Stage.Backup -> R.string.stage_backup; Stage.Apply -> R.string.stage_apply
    Stage.Save -> R.string.stage_save; Stage.Verify -> R.string.stage_verify; Stage.Complete -> R.string.stage_complete
}

