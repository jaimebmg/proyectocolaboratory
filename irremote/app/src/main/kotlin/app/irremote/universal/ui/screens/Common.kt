package app.irremote.universal.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.irremote.core.model.Confidence
import app.irremote.core.model.DeviceType
import app.irremote.core.model.StdKey
import app.irremote.universal.R

@StringRes
fun keyLabelRes(key: StdKey): Int? = when (key) {
    StdKey.POWER -> R.string.key_power
    StdKey.POWER_ON -> R.string.key_power_on
    StdKey.POWER_OFF -> R.string.key_power_off
    StdKey.VOL_UP -> R.string.key_vol_up
    StdKey.VOL_DOWN -> R.string.key_vol_down
    StdKey.MUTE -> R.string.key_mute
    StdKey.CH_UP -> R.string.key_ch_up
    StdKey.CH_DOWN -> R.string.key_ch_down
    StdKey.UP -> R.string.key_up
    StdKey.DOWN -> R.string.key_down
    StdKey.LEFT -> R.string.key_left
    StdKey.RIGHT -> R.string.key_right
    StdKey.OK -> R.string.key_ok
    StdKey.MENU -> R.string.key_menu
    StdKey.HOME -> R.string.key_home
    StdKey.BACK -> R.string.key_back
    StdKey.EXIT -> R.string.key_exit
    StdKey.INFO -> R.string.key_info
    StdKey.GUIDE -> R.string.key_guide
    StdKey.INPUT -> R.string.key_input
    StdKey.PLAY -> R.string.key_play
    StdKey.PAUSE -> R.string.key_pause
    StdKey.STOP -> R.string.key_stop
    StdKey.REWIND -> R.string.key_rewind
    StdKey.FORWARD -> R.string.key_forward
    StdKey.PREV -> R.string.key_prev
    StdKey.NEXT -> R.string.key_next
    StdKey.RECORD -> R.string.key_record
    StdKey.RED -> R.string.key_red
    StdKey.GREEN -> R.string.key_green
    StdKey.YELLOW -> R.string.key_yellow
    StdKey.BLUE -> R.string.key_blue
    StdKey.NETFLIX -> R.string.key_netflix
    StdKey.PRIME_VIDEO -> R.string.key_prime_video
    StdKey.YOUTUBE -> R.string.key_youtube
    StdKey.DISNEY_PLUS -> R.string.key_disney_plus
    StdKey.SETTINGS -> R.string.key_settings
    StdKey.Q_MENU -> R.string.key_q_menu
    StdKey.APPS -> R.string.key_apps
    StdKey.CH_LIST -> R.string.key_ch_list
    StdKey.FAVORITES -> R.string.key_favorites
    StdKey.SUBTITLE -> R.string.key_subtitle
    StdKey.TEXT -> R.string.key_text
    StdKey.ASPECT -> R.string.key_aspect
    StdKey.SLEEP -> R.string.key_sleep
    StdKey.TEMP_UP -> R.string.key_temp_up
    StdKey.TEMP_DOWN -> R.string.key_temp_down
    StdKey.MODE -> R.string.key_mode
    StdKey.FAN_SPEED -> R.string.key_fan_speed
    StdKey.SWING -> R.string.key_swing
    StdKey.TIMER -> R.string.key_timer
    else -> null // digits use their own character
}

@Composable
fun keyLabel(key: StdKey): String {
    val res = keyLabelRes(key)
    return if (res != null) stringResource(res) else key.defaultLabel
}

@StringRes
fun typeLabelRes(type: DeviceType): Int = when (type) {
    DeviceType.TV -> R.string.type_tv
    DeviceType.STB -> R.string.type_stb
    DeviceType.AC -> R.string.type_ac
    DeviceType.AUDIO -> R.string.type_audio
    DeviceType.DVD -> R.string.type_dvd
    DeviceType.PROJECTOR -> R.string.type_projector
    DeviceType.FAN -> R.string.type_fan
    DeviceType.CUSTOM -> R.string.type_custom
}

@StringRes
fun confidenceLabelRes(c: Confidence): Int = when (c) {
    Confidence.HIGH -> R.string.confidence_high
    Confidence.MEDIUM -> R.string.confidence_medium
    Confidence.LOW -> R.string.confidence_low
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/**
 * A remote-control key. It reports press-down and release separately (needed for
 * hold-to-repeat); it is not a Material Button because those only expose clicks.
 */
@Composable
fun RemoteKey(
    label: String,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    haptics: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    val currentPress by rememberUpdatedState(onPress)
    val currentRelease by rememberUpdatedState(onRelease)
    val haptic = LocalHapticFeedback.current
    val hapticsOn by rememberUpdatedState(haptics)
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .alpha(if (dimmed) 0.35f else 1f)
            .clip(RoundedCornerShape(14.dp))
            .background(if (pressed) containerColor.copy(alpha = 0.55f) else containerColor)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                // Accessibility services activate the key as a tap (press + release).
                onClick {
                    currentPress()
                    currentRelease()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        if (hapticsOn) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentPress()
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            currentRelease()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
        )
    }
}

/** Label shown for a button: localized for standard keys left at their default label. */
@Composable
fun buttonDisplayLabel(button: app.irremote.core.model.RemoteButton): String {
    val key = button.key
    return if (key != null && button.label == key.defaultLabel) keyLabel(key) else button.label
}
