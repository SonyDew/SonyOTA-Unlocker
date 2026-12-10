package de.sonydev.otaunlocker

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    private val device = Device("Xiaomi", "23127PN0CG", "houji", "17", "OS4.0.2.0.XNCMIXM", "DE", "2026-11-01")
    private val original = CarrierValues("TF", "TF-262")
    private val standard = CarrierValues.standard

    private inner class Rig {
        var phone = device
        val properties = mutableMapOf<Property, String?>(
            Property.Cota to "true", Property.Carrier to original.carrier,
            Property.Name to "", Property.Channel to original.channel
        )
        val calls = mutableListOf<RootCommand>()
        var identity = ShellResult(0, "uid=0(root) gid=0(root)")
        var fault: (RootCommand) -> ShellResult? = { null }
        var verifyMismatch = false
        var item: Backup? = null
        var marker: Int? = null
        val reader = SystemPropertyReader { properties[it] }
        val root = RootAccessManager { command ->
            calls += command
            fault(command) ?: when (command) {
                RootCommand.Identity -> identity
                is RootCommand.Write -> {
                    checkNotNull(item)
                    properties[command.property] = if (verifyMismatch && command.value == "normal") "TF-262" else command.value
                    ShellResult(0)
                }
                else -> ShellResult(0)
            }
        }
        val backupRepo = object : BackupRepository {
            override suspend fun get() = item
            override suspend fun save(backup: Backup) { item = backup }
            override suspend fun bootMarker() = marker
            override suspend fun markBoot(boot: Int?) { marker = boot }
        }
        val diag = DiagnosticManager(reader) { phone }
        val transaction = ConfigurationTransaction(root, reader)
        val unlocker = UnlockEngine(root, diag, backupRepo, transaction, { 8 }, { 42 })
        val restore = RestoreEngine(root, diag, backupRepo, transaction)
        fun pair() = CarrierValues(properties.getValue(Property.Carrier)!!, properties.getValue(Property.Channel)!!)
        fun set(pair: CarrierValues) {
            properties[Property.Carrier] = pair.carrier
            properties[Property.Channel] = pair.channel
        }
    }

    @Test fun telefonica() = runBlocking {
        val result = Rig().diag.read().detection
        assertEquals(LockStatus.Locked, result.status)
        assertEquals("Telefónica", result.operator?.displayName)
        assertEquals("DE", result.country)
        assertEquals(Compatibility.Confirmed, result.compatibility)
    }

    @Test fun standardWithoutRoot() = runBlocking {
        val rig = Rig()
        rig.set(standard)
        rig.identity = ShellResult(127)
        assertEquals(LockStatus.Unlocked, rig.diag.read().detection.status)
        assertTrue(rig.calls.isEmpty())
    }

    @Test fun unknownOperatorRemainsLocked() = runBlocking {
        val rig = Rig()
        rig.set(CarrierValues("ZZ", "ZZ-262"))
        val result = rig.diag.read().detection
        assertEquals(LockStatus.Locked, result.status)
        assertNull(result.operator)
        assertEquals("ZZ", result.code)
    }

    @Test fun missingPropertyIsUnknown() = runBlocking {
        val rig = Rig()
        rig.properties[Property.Channel] = null
        assertEquals(LockStatus.Unknown, rig.diag.read().detection.status)
    }

    @Test fun contradictoryValuesAreUnknown() = runBlocking {
        val rig = Rig()
        rig.set(CarrierValues("XM", "TF-262"))
        assertEquals(LockStatus.Unknown, rig.diag.read().detection.status)
        assertEquals(Outcome.Rejected, rig.unlocker.unlock(true).outcome)
        assertTrue(rig.calls.isEmpty())
    }

    @Test fun rootMissing() = runBlocking {
        val rig = Rig()
        rig.identity = ShellResult(127)
        assertEquals(RootStatus.Missing, rig.root.check())
    }

    @Test fun rootGranted() = runBlocking {
        assertEquals(RootStatus.Available, Rig().root.check())
    }

    @Test fun rootDenied() = runBlocking {
        val rig = Rig()
        rig.identity = ShellResult(1, stderr = "permission denied")
        assertEquals(RootStatus.Denied, rig.root.check())
    }

    @Test fun rootTimeout() = runBlocking {
        val rig = Rig()
        rig.identity = ShellResult(-1, timedOut = true)
        assertEquals(RootStatus.TimedOut, rig.root.check())
    }

    @Test fun managerOrSuBinaryDoesNotProveRoot() = runBlocking {
        val rig = Rig()
        rig.identity = ShellResult(0, "uid=2000(shell) gid=2000(shell)")
        assertEquals(RootStatus.Unknown, rig.root.check())
        assertEquals(Outcome.Rejected, rig.unlocker.unlock(true).outcome)
        assertTrue(rig.calls.all { it == RootCommand.Identity })
    }

    @Test fun firstSetpropFails() = runBlocking {
        val rig = Rig()
        rig.fault = { if (it == RootCommand.Write(Property.Carrier, "XM")) ShellResult(1, stderr = "SELinux") else null }
        assertEquals(Outcome.Failed, rig.unlocker.unlock(true).outcome)
        assertEquals(original, rig.pair())
        assertEquals(BackupResult.RolledBack, rig.item?.result)
    }

    @Test fun secondSetpropRollsBackFirst() = runBlocking {
        val rig = Rig()
        rig.fault = { if (it == RootCommand.Write(Property.Channel, "normal")) ShellResult(1) else null }
        assertEquals(Outcome.Failed, rig.unlocker.unlock(true).outcome)
        assertEquals(original, rig.pair())
    }

    @Test fun partialChangeIsReportedWhenRollbackFails() = runBlocking {
        val rig = Rig()
        rig.fault = {
            if (it == RootCommand.Write(Property.Channel, "normal") ||
                it == RootCommand.Write(Property.Carrier, "TF")) ShellResult(1) else null
        }
        assertEquals(Outcome.Partial, rig.unlocker.unlock(true).outcome)
        assertEquals(CarrierValues("XM", "TF-262"), rig.pair())
        assertEquals(BackupResult.RecoveryRequired, rig.item?.result)
    }

    @Test fun syncFailureRollsBack() = runBlocking {
        val rig = Rig()
        var count = 0
        rig.fault = { if (it == RootCommand.Sync && count++ == 0) ShellResult(1) else null }
        assertEquals(Stage.Save, rig.unlocker.unlock(true).stage)
        assertEquals(original, rig.pair())
    }

    @Test fun readbackMismatchIsFailure() = runBlocking {
        val rig = Rig()
        rig.verifyMismatch = true
        assertEquals(Stage.Verify, rig.unlocker.unlock(true).stage)
        assertEquals(original, rig.pair())
    }

    @Test fun stopUpdaterFailureIsSeparate() = runBlocking {
        val rig = Rig()
        rig.fault = { if (it == RootCommand.StopUpdater) ShellResult(1) else null }
        val result = rig.unlocker.unlock(true)
        assertEquals(Outcome.Success, result.outcome)
        assertTrue(result.updaterWarning)
        assertEquals(standard, rig.pair())
    }

    @Test fun unlockAndRestore() = runBlocking {
        val rig = Rig()
        assertEquals(Outcome.Success, rig.unlocker.unlock(true).outcome)
        assertEquals(standard, rig.pair())
        assertEquals(original, rig.item?.original)
        assertEquals(Outcome.Success, rig.restore.restore(true).outcome)
        assertEquals(original, rig.pair())
        assertEquals(BackupResult.Restored, rig.item?.result)
    }

    @Test fun restoreFailureKeepsRecoveryBackup() = runBlocking {
        val rig = Rig()
        rig.unlocker.unlock(true)
        rig.fault = { if (it == RootCommand.Write(Property.Channel, "TF-262")) ShellResult(1) else null }
        assertEquals(Outcome.Partial, rig.restore.restore(true).outcome)
        assertEquals(BackupResult.RecoveryRequired, rig.item?.result)
    }

    @Test fun invalidJson() {
        assertTrue(runCatching { BackupCodec.decode("{broken") }.isFailure)
    }

    @Test fun maliciousBackupIsRejected() {
        val backup = Backup(original, device.model, device.codename, device.firmware, 42)
        val malicious = BackupCodec.encode(backup).replace("TF-262", "TF-262; reboot")
        assertTrue(runCatching { BackupCodec.decode(malicious) }.isFailure)
        assertEquals(backup, BackupCodec.decode(BackupCodec.encode(backup)))
    }

    @Test fun incompatibleBackupIsRejected() = runBlocking {
        val rig = Rig()
        rig.item = Backup(original, device.model, "another-device", device.firmware, 42)
        assertEquals(Outcome.Rejected, rig.restore.restore(true).outcome)
        assertTrue(rig.calls.isEmpty())
    }

    @Test fun rebootMustBeObserved() {
        assertEquals(Persistence.Pending, persistence(8, 8, true))
        assertEquals(Persistence.Pending, persistence(8, null, true))
        assertEquals(Persistence.Verified, persistence(8, 9, true))
        assertEquals(Persistence.None, persistence(8, 9, false))
    }

    @Test fun secondUnlockPreservesOriginal() = runBlocking {
        val rig = Rig()
        rig.unlocker.unlock(true)
        val saved = rig.item
        rig.calls.clear()
        assertEquals(Outcome.Rejected, rig.unlocker.unlock(true).outcome)
        assertEquals(saved, rig.item)
        assertTrue(rig.calls.isEmpty())
    }

    @Test fun unsupportedDeviceCannotWrite() = runBlocking {
        val rig = Rig()
        rig.phone = device.copy(maker = "Google")
        assertEquals(Compatibility.Unsupported, rig.diag.read().detection.compatibility)
        assertEquals(Outcome.Rejected, rig.unlocker.unlock(true).outcome)
        assertTrue(rig.calls.isEmpty())
    }

    @Test fun noWritesWithoutRoot() = runBlocking {
        val rig = Rig()
        rig.identity = ShellResult(127)
        assertEquals(Outcome.Rejected, rig.unlocker.unlock(true).outcome)
        assertEquals(listOf(RootCommand.Identity), rig.calls)
        assertEquals(original, rig.pair())
    }

    @Test fun noCommandsBeforeConfirmation() = runBlocking {
        val rig = Rig()
        assertEquals(Outcome.Rejected, rig.unlocker.unlock(false).outcome)
        assertEquals(Outcome.Rejected, rig.restore.restore(false).outcome)
        assertFalse(rig.root.reboot(false))
        assertTrue(rig.calls.isEmpty())
    }
}
