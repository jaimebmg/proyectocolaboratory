package app.irremote.core.model

import app.irremote.core.ir.IrProtocol
import app.irremote.core.json.Json
import app.irremote.core.json.asList
import app.irremote.core.json.asObject
import app.irremote.core.json.bool
import app.irremote.core.json.int
import app.irremote.core.json.str
import app.irremote.core.json.strOrNull

/**
 * JSON (de)serialization of [AppData]. Used both for the on-disk store and for the
 * user visible backup/restore files. Format version 1 (see docs/CODEBASE.md).
 */
object BackupCodec {
    const val FORMAT = "irremote-backup"
    const val VERSION = 1

    class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

    fun encode(data: AppData, pretty: Boolean = true): String =
        Json.write(toMap(data), pretty)

    fun decode(text: String): AppData {
        try {
            val root = Json.parse(text).asObject("root")
            val format = root.strOrNull("format")
            if (format != null && format != FORMAT) throw BackupException("Unknown format '$format'")
            val version = root.int("version", 1)
            if (version > VERSION) throw BackupException("Backup version $version is newer than supported ($VERSION)")
            val devices = (root["devices"] ?: emptyList<Any?>()).asList("devices").map { decodeDevice(it) }
            val macros = (root["macros"] ?: emptyList<Any?>()).asList("macros").map { decodeMacro(it) }
            val settings = root["settings"]?.let { decodeSettings(it) } ?: AppSettings()
            return AppData(devices, macros, settings.sanitized())
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("Invalid backup: ${e.message}", e)
        }
    }

    // ---- encoding -----------------------------------------------------------------------

    private fun toMap(d: AppData): Map<String, Any?> = linkedMapOf(
        "format" to FORMAT,
        "version" to VERSION,
        "settings" to linkedMapOf(
            "haptics" to d.settings.haptics,
            "repeatIntervalMs" to d.settings.repeatIntervalMs,
            "theme" to d.settings.theme.id,
            "defaultMacroDelayMs" to d.settings.defaultMacroDelayMs,
        ),
        "devices" to d.devices.map { deviceMap(it) },
        "macros" to d.macros.map { macroMap(it) },
    )

    private fun deviceMap(d: Device): Map<String, Any?> = linkedMapOf(
        "id" to d.id,
        "name" to d.name,
        "room" to d.room,
        "type" to d.type.id,
        "brand" to d.brand,
        "favorite" to d.favorite,
        "buttons" to d.buttons.map { buttonMap(it) },
    )

    private fun buttonMap(b: RemoteButton): Map<String, Any?> = linkedMapOf(
        "id" to b.id,
        "key" to b.key?.id,
        "label" to b.label,
        "repeatable" to b.repeatable,
        "action" to actionMap(b.action),
    )

    private fun actionMap(a: ButtonAction): Map<String, Any?> = when (a) {
        is ButtonAction.Protocol -> linkedMapOf(
            "kind" to "protocol",
            "protocol" to a.protocol.id,
            "address" to a.address,
            "command" to a.command,
            "extra" to a.extra,
        )
        is ButtonAction.ProntoHex -> linkedMapOf("kind" to "pronto", "hex" to a.hex)
        is ButtonAction.Raw -> linkedMapOf(
            "kind" to "raw",
            "frequency" to a.frequencyHz,
            "pattern" to a.pattern.toList(),
        )
    }

    private fun macroMap(m: Macro): Map<String, Any?> = linkedMapOf(
        "id" to m.id,
        "name" to m.name,
        "favorite" to m.favorite,
        "steps" to m.steps.map { s ->
            when (s) {
                is MacroStep.Press -> linkedMapOf("type" to "press", "deviceId" to s.deviceId, "buttonId" to s.buttonId)
                is MacroStep.Wait -> linkedMapOf("type" to "wait", "millis" to s.millis)
            }
        },
    )

    // ---- decoding -----------------------------------------------------------------------

    private fun decodeSettings(v: Any?): AppSettings {
        val o = v.asObject("settings")
        val def = AppSettings()
        return AppSettings(
            haptics = o.bool("haptics", def.haptics),
            repeatIntervalMs = o.int("repeatIntervalMs", def.repeatIntervalMs),
            theme = ThemeMode.fromId(o.strOrNull("theme")),
            defaultMacroDelayMs = o.int("defaultMacroDelayMs", def.defaultMacroDelayMs),
        )
    }

    private fun decodeDevice(v: Any?): Device {
        val o = v.asObject("device")
        return Device(
            id = o.str("id"),
            name = o.str("name"),
            room = o.str("room", ""),
            type = DeviceType.fromId(o.strOrNull("type")),
            brand = o.str("brand", ""),
            favorite = o.bool("favorite", false),
            buttons = (o["buttons"] ?: emptyList<Any?>()).asList("buttons").map { decodeButton(it) },
        )
    }

    private fun decodeButton(v: Any?): RemoteButton {
        val o = v.asObject("button")
        val key = StdKey.fromId(o.strOrNull("key"))
        return RemoteButton(
            id = o.str("id"),
            key = key,
            label = o.str("label", key?.defaultLabel ?: ""),
            action = decodeAction(o["action"]),
            repeatable = o.bool("repeatable", key?.repeatable ?: false),
        )
    }

    private fun decodeAction(v: Any?): ButtonAction {
        val o = v.asObject("action")
        return when (val kind = o.str("kind")) {
            "protocol" -> {
                val pid = o.str("protocol")
                val protocol = IrProtocol.fromId(pid) ?: throw BackupException("Unknown protocol '$pid'")
                ButtonAction.Protocol(protocol, o.int("address"), o.int("command"), o.int("extra", 0))
            }
            "pronto" -> ButtonAction.ProntoHex(o.str("hex"))
            "raw" -> {
                val list = o["pattern"].asList("pattern")
                val arr = IntArray(list.size) { i ->
                    when (val n = list[i]) {
                        is Long -> n.toInt()
                        is Double -> n.toInt()
                        else -> throw BackupException("pattern entries must be numbers")
                    }
                }
                ButtonAction.Raw(o.int("frequency"), arr)
            }
            else -> throw BackupException("Unknown action kind '$kind'")
        }
    }

    private fun decodeMacro(v: Any?): Macro {
        val o = v.asObject("macro")
        val steps = (o["steps"] ?: emptyList<Any?>()).asList("steps").map { sv ->
            val so = sv.asObject("step")
            when (val type = so.str("type")) {
                "press" -> MacroStep.Press(so.str("deviceId"), so.str("buttonId"))
                "wait" -> MacroStep.Wait(so.int("millis").coerceIn(0, Macro.MAX_WAIT_MS))
                else -> throw BackupException("Unknown step type '$type'")
            }
        }
        return Macro(o.str("id"), o.str("name"), steps, o.bool("favorite", false))
    }
}
