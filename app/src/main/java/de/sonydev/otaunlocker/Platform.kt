package de.sonydev.otaunlocker

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private suspend fun process(command: List<String>, seconds: Long): ShellResult = withContext(Dispatchers.IO) {
    val child = try {
        ProcessBuilder(command).start()
    } catch (e: IOException) {
        return@withContext ShellResult(if (e.message.orEmpty().contains("error=2")) 127 else 126, stderr = e.message.orEmpty())
    } catch (e: SecurityException) {
        return@withContext ShellResult(126, stderr = e.message.orEmpty())
    }
    try {
        coroutineScope {
            val stdout = async { child.inputStream.use { it.readBounded() } }
            val stderr = async { child.errorStream.use { it.readBounded() } }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
            while (!child.waitFor(100, TimeUnit.MILLISECONDS)) {
                ensureActive()
                if (System.nanoTime() >= deadline) {
                    child.destroyForcibly()
                    break
                }
            }
            if (System.nanoTime() >= deadline) {
                child.inputStream.close()
                child.errorStream.close()
                ShellResult(-1, timedOut = true)
            } else ShellResult(child.exitValue(), stdout.await().trim(), stderr.await().trim())
        }
    } finally {
        if (child.isAlive) child.destroyForcibly()
    }
}

private fun java.io.InputStream.readBounded(): String {
    val buffer = ByteArray(1024)
    val bytes = java.io.ByteArrayOutputStream()
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        val remaining = 4096 - bytes.size()
        if (remaining > 0) bytes.write(buffer, 0, minOf(n, remaining))
    }
    return bytes.toString(Charsets.UTF_8.name())
}

class AndroidPropertyReader : SystemPropertyReader {
    override suspend fun read(property: Property): String? =
        get(property.key)
    override suspend fun snapshot(): PropertySnapshot {
        val regionKey = "ro.miui.region"
        val keys = Property.entries.map(Property::key) + regionKey
        val script = keys.joinToString("; ") { key ->
            "printf '%s=' '$key'; /system/bin/getprop '$key' || exit 1"
        }
        val result = process(listOf("/system/bin/sh", "-c", script), 3)
        val values = if (result.ok) result.stdout.lineSequence().filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') } else emptyMap()
        return PropertySnapshot(Property.entries.associateWith { values[it.key] }, values[regionKey])
    }

    private suspend fun get(key: String): String? =
        process(listOf("/system/bin/getprop", key), 3).let { if (it.ok) it.stdout else null }
}

class SuExecutor : RootShellExecutor {
    override suspend fun execute(command: RootCommand): ShellResult {
        val action = when (command) {
            RootCommand.Identity -> "/system/bin/id"
            is RootCommand.Write -> "/system/bin/setprop ${command.property.key} '${command.value}'"
            RootCommand.Sync -> "/system/bin/sync"
            RootCommand.StopUpdater -> "/system/bin/am force-stop com.android.updater"
            RootCommand.Reboot -> "/system/bin/reboot"
        }
        val guarded = if (command == RootCommand.Identity) action else
            "[ \"\$(/system/bin/id -u)\" = 0 ] || exit 77; $action"
        return process(listOf("su", "-c", guarded), if (command == RootCommand.Identity) 45 else 15)
    }
}

private val Context.store by preferencesDataStore("ota_state")

class LocalBackupRepository(private val context: Context) : BackupRepository {
    private val saved = stringPreferencesKey("backup")
    private val boot = intPreferencesKey("unlock_boot_count")
    override suspend fun get() = context.store.data.first()[saved]?.let(BackupCodec::decode)
    override suspend fun save(backup: Backup) { context.store.edit { it[saved] = BackupCodec.encode(backup) } }
    override suspend fun bootMarker() = context.store.data.first()[boot]
    override suspend fun markBoot(boot: Int?) {
        context.store.edit { if (boot == null) it.remove(this.boot) else it[this.boot] = boot }
    }

}

data class ScreenState(
    val info: Diagnostic? = null,
    val root: RootStatus = RootStatus.Unknown,
    val backup: Backup? = null,
    val persistence: Persistence = Persistence.None,
    val busy: Boolean = false,
    val stage: Stage? = null,
    val result: OperationResult? = null,
    val didRestore: Boolean = false,
    @param:StringRes val notice: Int? = null
)

class MainModel(app: Application) : AndroidViewModel(app) {
    private val reader = AndroidPropertyReader()
    private val diagnostics = DiagnosticManager(reader) { region ->
        Device(Build.MANUFACTURER, Build.MODEL, Build.DEVICE, Build.VERSION.RELEASE,
            Build.VERSION.INCREMENTAL, region.orEmpty(), Build.VERSION.SECURITY_PATCH)
    }
    private val root = RootAccessManager(SuExecutor())
    private val backups = LocalBackupRepository(app)
    private val transaction = ConfigurationTransaction(root, reader)
    private val unlocker = UnlockEngine(root, diagnostics, backups, transaction, ::bootCount)
    private val restorer = RestoreEngine(root, diagnostics, backups, transaction)
    private val current = MutableStateFlow(ScreenState())
    val state = current.asStateFlow()

    init { refresh() }

    private fun bootCount() = runCatching {
        Settings.Global.getInt(getApplication<Application>().contentResolver, Settings.Global.BOOT_COUNT)
    }.getOrNull()

    private suspend fun snapshot() {
        val info = diagnostics.read()
        val backup = backups.get()
        val reboot = persistence(backups.bootMarker(), bootCount(), info.detection.status == LockStatus.Unlocked)
        current.update { it.copy(info = info, backup = backup, persistence = reboot) }
    }

    private fun perform(block: suspend () -> Unit) {
        if (current.value.busy) return
        current.update { it.copy(busy = true, notice = null) }
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { current.update { it.copy(notice = R.string.operation_interrupted) } }
            finally { current.update { it.copy(busy = false, stage = null) } }
        }
    }

    fun refresh() = perform { snapshot() }
    fun checkRoot() = perform {
        current.update { it.copy(stage = Stage.Root) }
        val status = root.check()
        current.update { it.copy(root = status) }
        snapshot()
    }
    fun configure(restore: Boolean, confirmed: Boolean) = perform {
        if (!confirmed) return@perform
        current.update { it.copy(result = null, didRestore = restore) }
        val report: (Stage) -> Unit = { stage -> current.update { it.copy(stage = stage) } }
        val result = withContext(NonCancellable) {
            if (restore) restorer.restore(true, report) else unlocker.unlock(true, report)
        }
        current.update {
            val access = RootStatus.entries.firstOrNull { status -> status.name == result.detail }
            it.copy(result = result, root = if (result.stage == Stage.Root) access ?: it.root else it.root)
        }
        snapshot()
    }
    fun reboot(confirmed: Boolean) = perform {
        if (confirmed && !root.reboot(true)) current.update { it.copy(notice = R.string.reboot_failed) }
    }
    fun dismissResult() { current.update { it.copy(result = null) } }

    fun export(uri: Uri) = perform {
        val item = backups.get() ?: return@perform
        withContext(Dispatchers.IO) {
            checkNotNull(getApplication<Application>().contentResolver.openOutputStream(uri, "wt"))
                .bufferedWriter(Charsets.UTF_8).use { it.write(BackupCodec.encode(item)) }
        }
        current.update { it.copy(notice = R.string.backup_exported) }
    }

    fun import(uri: Uri) = perform {
        val imported = withContext(Dispatchers.IO) {
            runCatching {
                val stream = checkNotNull(getApplication<Application>().contentResolver.openInputStream(uri))
                val bytes = stream.use { input ->
                    val buffer = ByteArray(8193)
                    var size = 0
                    while (size < buffer.size) {
                        val count = input.read(buffer, size, buffer.size - size)
                        if (count < 0) break
                        size += count
                    }
                    buffer.copyOf(size)
                }
                require(bytes.size <= 8192)
                BackupCodec.decode(bytes.toString(Charsets.UTF_8))
            }.getOrNull()
        }
        val device = diagnostics.read().device
        val existing = backups.get()
        if (imported == null || !imported.matches(device) ||
            (existing != null && (!existing.matches(device) || existing.original != imported.original))) {
            current.update { it.copy(notice = R.string.backup_invalid) }
            return@perform
        }
        if (existing == null) backups.save(imported)
        current.update { it.copy(notice = R.string.backup_imported) }
        snapshot()
    }
}


