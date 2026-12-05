package app.irremote.universal.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.irremote.core.codes.BrandDatabase
import app.irremote.core.codes.BrandEntry
import app.irremote.core.codes.CodeProfile
import app.irremote.core.model.Device
import app.irremote.core.model.DeviceType
import app.irremote.core.model.Ids
import app.irremote.universal.AppContainer
import app.irremote.universal.domain.SendResult
import kotlinx.coroutines.launch

enum class WizardStep { TYPE, BRAND, TEST, NAME }

/** State machine of the "add device" assistant. */
class WizardViewModel(private val container: AppContainer) : ViewModel() {
    var step by mutableStateOf(WizardStep.TYPE)
        private set
    var type by mutableStateOf(DeviceType.TV)
        private set
    var entry by mutableStateOf<BrandEntry?>(null)
        private set
    var profileIndex by mutableIntStateOf(0)
        private set
    var exhausted by mutableStateOf(false)
        private set
    var lastResult by mutableStateOf<SendResult?>(null)
        private set
    var sentOnce by mutableStateOf(false)
        private set

    val hasEmitter: Boolean get() = container.transmitter.hasEmitter

    val currentProfile: CodeProfile?
        get() = entry?.profiles?.getOrNull(profileIndex)

    fun entries(): List<BrandEntry> = BrandDatabase.entriesFor(type)

    fun chooseType(t: DeviceType) {
        type = t
        entry = null
        step = WizardStep.BRAND
    }

    fun chooseBrand(e: BrandEntry) {
        entry = e
        profileIndex = 0
        exhausted = false
        sentOnce = false
        lastResult = null
        step = WizardStep.TEST
    }

    /** Skips the test and goes to naming an empty device (custom/other brand). */
    fun chooseEmpty() {
        entry = null
        step = WizardStep.NAME
    }

    /** Sends the profile's test key (usually Power) once. */
    fun sendTest() {
        val p = currentProfile ?: return
        val key = p.testKey ?: return
        val action = p.actionFor(key) ?: return
        viewModelScope.launch {
            lastResult = container.sender.tap("wizard-test", action)
            sentOnce = true
        }
    }

    /** The user answered "No": move to the next alternative code set. */
    fun testFailedTryNext() {
        val e = entry ?: return
        if (profileIndex + 1 < e.profiles.size) {
            profileIndex += 1
            sentOnce = false
            lastResult = null
        } else {
            exhausted = true
        }
    }

    /** The user answered "Yes". */
    fun testWorked() {
        step = WizardStep.NAME
    }

    /** Restarts the list of code sets after running out of candidates. */
    fun retryFromFirst() {
        profileIndex = 0
        exhausted = false
        sentOnce = false
        lastResult = null
    }

    fun back() {
        when (step) {
            WizardStep.TYPE -> Unit
            WizardStep.BRAND -> step = WizardStep.TYPE
            WizardStep.TEST -> step = WizardStep.BRAND
            WizardStep.NAME -> step = if (entry != null) WizardStep.TEST else WizardStep.BRAND
        }
    }

    /** Builds the final device from the confirmed profile (or empty when none). */
    fun buildDevice(name: String, room: String): Device {
        val e = entry
        val profile = if (e != null) currentProfile else null
        return Device(
            id = Ids.newId(),
            name = name.trim(),
            room = room.trim(),
            type = type,
            brand = e?.brand ?: "",
            buttons = profile?.toButtons() ?: emptyList(),
        )
    }

    fun defaultName(typeLabel: String): String {
        val brand = entry?.brand
        return if (brand.isNullOrBlank()) typeLabel else "$typeLabel $brand"
    }
}
