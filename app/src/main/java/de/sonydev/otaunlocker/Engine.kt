package de.sonydev.otaunlocker

import java.util.Locale
import org.json.JSONObject

enum class Property(val key: String) {
    Cota("ro.miui.carrier.cota"),
    Carrier("persist.sys.cota.carrier"),
    Name("persist.sys.carrier.name"),
    Channel("persist.sys.lockzone.channel")
}

data class CarrierValues(val carrier: String, val channel: String) {
    fun valid() = validValue(carrier) && validValue(channel)
    companion object {
        val standard = CarrierValues("XM", "normal")
        private val token = Regex("[A-Za-z0-9._-]{0,64}")
        fun validValue(value: String) = token.matches(value)
    }
}

data class Device(
    val maker: String, val model: String, val codename: String, val android: String,
    val firmware: String, val region: String, val patch: String
)

enum class Compatibility { Confirmed, Experimental, Unsupported }

class DeviceCompatibilityManager {
    fun assess(device: Device, pair: CarrierValues?): Compatibility = when {
        device.maker.lowercase(Locale.ROOT) !in setOf("xiaomi", "redmi", "poco") ||
            device.codename.isBlank() || device.model.isBlank() ||
            !Regex("(OS|V)\\d.+").matches(device.firmware) -> Compatibility.Unsupported
        device.codename == "houji" && device.firmware in setOf("OS3.0.305.0.WNCMIXM", "OS4.0.2.0.XNCMIXM") &&
            pair in setOf(CarrierValues("TF", "TF-262"), CarrierValues.standard) -> Compatibility.Confirmed
        else -> Compatibility.Experimental
    }
}

enum class LockStatus { Locked, Unlocked, Unknown }
data class Detection(
    val status: LockStatus, val operator: Carrier?, val code: String?, val country: String?,
    val values: CarrierValues?, val properties: Map<Property, String?>, val compatibility: Compatibility
)

class CarrierDetectionEngine(private val compatibility: DeviceCompatibilityManager = DeviceCompatibilityManager()) {
    fun detect(device: Device, properties: Map<Property, String?>): Detection {
        val channel = properties[Property.Channel]
        val carrier = properties[Property.Carrier]
        val name = properties[Property.Name]
        val pair = if (channel != null && carrier != null) CarrierValues(carrier, channel) else null
        val support = compatibility.assess(device, pair)
        val match = channel?.let { Regex("([A-Z][A-Z0-9])(?:-([0-9]{3}))?").matchEntire(it) }
        val channelCode = match?.groupValues?.get(1)
        val code = channelCode ?: carrier?.takeIf { it.isNotBlank() }
        val country = when (match?.groupValues?.get(2)) {
            "262" -> "DE"; "214" -> "ES"; "208" -> "FR"; "234", "235" -> "GB"; "222" -> "IT"
            "232" -> "AT"; "228" -> "CH"; "260" -> "PL"; "204" -> "NL"; "268" -> "PT"
            else -> null
        }
        val status = when {
            support == Compatibility.Unsupported || pair == null || !pair.valid() ||
                name == null || properties[Property.Cota] !in setOf("true", "false") -> LockStatus.Unknown
            pair == CarrierValues.standard && name in setOf("", "XM", "normal") -> LockStatus.Unlocked
            properties[Property.Cota] == "true" && match != null && channelCode != "XM" &&
                carrier == channelCode && name in setOf("", carrier, channel) -> LockStatus.Locked
            else -> LockStatus.Unknown
        }
        val operator = if (code == "XM") XIAOMI_DEFAULT else CARRIER_REGISTRY[code]
        return Detection(status, operator, code, country, pair, properties, support)
    }
}

data class PropertySnapshot(val properties: Map<Property, String?>, val region: String? = null)

fun interface SystemPropertyReader {
    suspend fun read(property: Property): String?
    suspend fun snapshot(): PropertySnapshot =
        PropertySnapshot(Property.entries.associateWith { read(it) })
}

data class Diagnostic(val device: Device, val detection: Detection)

class DiagnosticManager(private val reader: SystemPropertyReader, private val device: (String?) -> Device) {
    private val engine = CarrierDetectionEngine()
    suspend fun read(): Diagnostic {
        val snapshot = reader.snapshot()
        val identity = device(snapshot.region)
        return Diagnostic(identity, engine.detect(identity, snapshot.properties))
    }
}

enum class RootStatus { Available, Missing, Denied, Unknown, TimedOut }
data class ShellResult(val exit: Int, val stdout: String = "", val stderr: String = "", val timedOut: Boolean = false) {
    val ok get() = exit == 0 && !timedOut && stderr.isBlank()
}
sealed interface RootCommand {
    data object Identity : RootCommand
    data class Write(val property: Property, val value: String) : RootCommand {
        init {
            require(property == Property.Carrier || property == Property.Channel)
            require(CarrierValues.validValue(value))
        }
    }
    data object Sync : RootCommand
    data object StopUpdater : RootCommand
    data object Reboot : RootCommand
}

fun interface RootShellExecutor { suspend fun execute(command: RootCommand): ShellResult }

class RootAccessManager(private val shell: RootShellExecutor) {
    suspend fun check(): RootStatus {
        val result = shell.execute(RootCommand.Identity)
        return when {
            result.timedOut -> RootStatus.TimedOut
            result.exit == 127 -> RootStatus.Missing
            result.ok && Regex("^uid=0(?:\\(root\\))?(?:\\s|$)").containsMatchIn(result.stdout.trim()) -> RootStatus.Available
            result.exit != 0 -> RootStatus.Denied
            else -> RootStatus.Unknown
        }
    }
    internal suspend fun run(command: RootCommand) = shell.execute(command)
    suspend fun reboot(confirmed: Boolean): Boolean =
        confirmed && check() == RootStatus.Available && run(RootCommand.Reboot).ok
}

enum class BackupResult { Prepared, Unlocked, Restored, RolledBack, RecoveryRequired }

data class Backup(
    val original: CarrierValues, val model: String, val codename: String, val firmware: String,
    val created: Long, val appVersion: String = "1.0.0", val result: BackupResult = BackupResult.Prepared
) {
    fun matches(device: Device) = model == device.model && codename == device.codename && firmware == device.firmware
}

object BackupCodec {
    fun encode(backup: Backup): String = JSONObject()
        .put("schema", 1)
        .put("carrier", backup.original.carrier).put("channel", backup.original.channel)
        .put("model", backup.model).put("codename", backup.codename).put("firmware", backup.firmware)
        .put("created", backup.created).put("appVersion", backup.appVersion).put("result", backup.result.name)
        .toString(2)

    fun decode(text: String): Backup {
        require(text.length <= 8192)
        val json = JSONObject(text)
        val keys = setOf("schema", "carrier", "channel", "model", "codename", "firmware", "created", "appVersion", "result")
        require(json.keys().asSequence().toSet() == keys && json.get("schema") == 1)
        fun string(key: String) = json.get(key) as? String ?: error("Invalid string field")
        val pair = CarrierValues(string("carrier"), string("channel"))
        require(pair.valid() && pair != CarrierValues.standard)
        fun field(key: String) = string(key).also { value ->
            require(value.length in 1..128 && value.none(Char::isISOControl))
        }
        val created = json.get("created") as? Number ?: error("Invalid timestamp")
        require(created is Long || created is Int)
        require(created.toLong() > 0)
        val result = BackupResult.valueOf(field("result"))
        return Backup(pair, field("model"), field("codename"), field("firmware"), created.toLong(), field("appVersion"), result)
    }
}

enum class Persistence { None, Pending, Verified }
fun persistence(savedBoot: Int?, currentBoot: Int?, unlocked: Boolean): Persistence = when {
    savedBoot == null || !unlocked -> Persistence.None
    savedBoot >= 0 && currentBoot != null && currentBoot > savedBoot -> Persistence.Verified
    else -> Persistence.Pending
}

interface BackupRepository {
    suspend fun get(): Backup?
    suspend fun save(backup: Backup)
    suspend fun bootMarker(): Int?
    suspend fun markBoot(boot: Int?)
}

enum class Stage { Compatibility, Root, Read, Backup, Apply, Save, Verify, Complete }
enum class Outcome { Success, Rejected, Failed, Partial }
data class OperationResult(val outcome: Outcome, val stage: Stage, val detail: String = "", val updaterWarning: Boolean = false)

class ConfigurationTransaction(
    private val root: RootAccessManager, private val reader: SystemPropertyReader
) {
    suspend fun apply(values: CarrierValues, stage: (Stage) -> Unit): OperationResult {
        stage(Stage.Apply)
        for ((property, value) in listOf(Property.Carrier to values.carrier, Property.Channel to values.channel)) {
            val result = root.run(RootCommand.Write(property, value))
            if (!result.ok || result.stdout.isNotBlank()) return error(Stage.Apply, property.key, result)
            if (reader.read(property) != value) return OperationResult(Outcome.Failed, Stage.Verify, property.key)
        }
        stage(Stage.Save)
        val sync = root.run(RootCommand.Sync)
        if (!sync.ok || sync.stdout.isNotBlank()) return error(Stage.Save, "sync", sync)
        stage(Stage.Verify)
        if (reader.read(Property.Carrier) != values.carrier || reader.read(Property.Channel) != values.channel) {
            return OperationResult(Outcome.Failed, Stage.Verify)
        }
        return OperationResult(Outcome.Success, Stage.Verify)
    }

    private fun error(stage: Stage, key: String, result: ShellResult) = OperationResult(
        Outcome.Failed, stage, "$key [${result.exit}] ${result.stderr.ifBlank { result.stdout }.take(240)}".trim()
    )

    suspend fun stopUpdater() = root.run(RootCommand.StopUpdater).ok
}

class UnlockEngine(
    private val root: RootAccessManager, private val diagnostics: DiagnosticManager,
    private val backups: BackupRepository, private val transaction: ConfigurationTransaction,
    private val boot: () -> Int?, private val clock: () -> Long = System::currentTimeMillis
) {
    suspend fun unlock(confirmed: Boolean, stage: (Stage) -> Unit = {}): OperationResult {
        if (!confirmed) return OperationResult(Outcome.Rejected, Stage.Compatibility)
        stage(Stage.Compatibility)
        if (!eligible(diagnostics.read())) return OperationResult(Outcome.Rejected, Stage.Compatibility)
        stage(Stage.Root)
        val status = root.check()
        if (status != RootStatus.Available) return OperationResult(Outcome.Rejected, Stage.Root, status.name)
        stage(Stage.Read)
        val snapshot = diagnostics.read()
        if (!eligible(snapshot)) return OperationResult(Outcome.Rejected, Stage.Read)
        val original = checkNotNull(snapshot.detection.values)
        stage(Stage.Backup)
        val d = snapshot.device
        val existing = backups.get()
        if (existing != null && (!existing.matches(d) || existing.original != original)) {
            return OperationResult(Outcome.Rejected, Stage.Backup)
        }
        val backup = existing ?: Backup(original, d.model, d.codename, d.firmware, clock())
        backups.markBoot(null)
        backups.save(backup.copy(result = BackupResult.Prepared))
        val result = transaction.apply(CarrierValues.standard, stage)
        if (result.outcome != Outcome.Success) {
            val rollback = transaction.apply(original) {}
            backups.save(backup.copy(result = if (rollback.outcome == Outcome.Success) BackupResult.RolledBack else BackupResult.RecoveryRequired))
            return if (rollback.outcome == Outcome.Success) result
            else result.copy(outcome = Outcome.Partial, detail = listOf(result.detail, rollback.detail).filter(String::isNotBlank).joinToString(" / "))
        }
        backups.save(backup.copy(result = BackupResult.Unlocked))
        backups.markBoot(boot() ?: -1)
        val warning = !transaction.stopUpdater()
        stage(Stage.Complete)
        return OperationResult(Outcome.Success, Stage.Complete, updaterWarning = warning)
    }

    private fun eligible(info: Diagnostic) = info.detection.compatibility != Compatibility.Unsupported &&
        info.detection.status == LockStatus.Locked
}

class RestoreEngine(
    private val root: RootAccessManager, private val diagnostics: DiagnosticManager,
    private val backups: BackupRepository, private val transaction: ConfigurationTransaction
) {
    suspend fun restore(confirmed: Boolean, stage: (Stage) -> Unit = {}): OperationResult {
        if (!confirmed) return OperationResult(Outcome.Rejected, Stage.Compatibility)
        stage(Stage.Compatibility)
        val backup = backups.get() ?: return OperationResult(Outcome.Rejected, Stage.Backup)
        val current = diagnostics.read()
        if (!backup.matches(current.device) || !backup.original.valid() || backup.original == CarrierValues.standard ||
            current.detection.compatibility == Compatibility.Unsupported) return OperationResult(Outcome.Rejected, Stage.Compatibility)
        stage(Stage.Root)
        val access = root.check()
        if (access != RootStatus.Available) return OperationResult(Outcome.Rejected, Stage.Root, access.name)
        backups.markBoot(null)
        backups.save(backup.copy(result = BackupResult.Prepared))
        val result = transaction.apply(backup.original, stage)
        if (result.outcome != Outcome.Success) {
            backups.save(backup.copy(result = BackupResult.RecoveryRequired))
            return result.copy(outcome = Outcome.Partial)
        }
        backups.save(backup.copy(result = BackupResult.Restored))
        val warning = !transaction.stopUpdater()
        stage(Stage.Complete)
        return OperationResult(Outcome.Success, Stage.Complete, updaterWarning = warning)
    }
}

