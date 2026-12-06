package app.irremote.core.model

/** Device categories. [id] is persisted in JSON; never rename. */
enum class DeviceType(val id: String, val experimental: Boolean = false) {
    TV("tv"),
    STB("stb"),
    AC("ac", experimental = true),
    AUDIO("audio"),
    DVD("dvd"),
    PROJECTOR("projector"),
    FAN("fan"),
    CUSTOM("custom");

    companion object {
        fun fromId(id: String?): DeviceType = values().firstOrNull { it.id == id } ?: CUSTOM
    }
}

/** How sure we are that a code profile is right for the *brand's typical models*. */
enum class Confidence {
    /** Published by the manufacturer / extensively documented; still model dependent. */
    HIGH,

    /** Seen in several community sources but not cross-checked against hardware. Needs the interactive test. */
    MEDIUM,

    /** Unverified or partial. Always needs the interactive test. */
    LOW;

    companion object {
        fun fromName(name: String?): Confidence = values().firstOrNull { it.name == name } ?: LOW
    }
}

enum class ThemeMode(val id: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark"), DYNAMIC("dynamic");

    companion object {
        fun fromId(id: String?): ThemeMode = values().firstOrNull { it.id == id } ?: SYSTEM
    }
}

/**
 * Standard keys of a universal remote. [id] is persisted in JSON.
 * [defaultLabel] is a neutral short label (the app localizes keys it knows).
 * [repeatable] keys auto-repeat while held (volume, navigation...).
 */
enum class StdKey(val id: String, val defaultLabel: String, val repeatable: Boolean = false) {
    POWER("power", "Power"),
    POWER_ON("power_on", "On"),
    POWER_OFF("power_off", "Off"),
    VOL_UP("vol_up", "Vol +", true),
    VOL_DOWN("vol_down", "Vol -", true),
    MUTE("mute", "Mute"),
    CH_UP("ch_up", "Ch +", true),
    CH_DOWN("ch_down", "Ch -", true),
    UP("up", "Up", true),
    DOWN("down", "Down", true),
    LEFT("left", "Left", true),
    RIGHT("right", "Right", true),
    OK("ok", "OK"),
    MENU("menu", "Menu"),
    HOME("home", "Home"),
    BACK("back", "Back"),
    EXIT("exit", "Exit"),
    INFO("info", "Info"),
    GUIDE("guide", "Guide"),
    INPUT("input", "Input"),
    NUM_0("0", "0"),
    NUM_1("1", "1"),
    NUM_2("2", "2"),
    NUM_3("3", "3"),
    NUM_4("4", "4"),
    NUM_5("5", "5"),
    NUM_6("6", "6"),
    NUM_7("7", "7"),
    NUM_8("8", "8"),
    NUM_9("9", "9"),
    PLAY("play", "Play"),
    PAUSE("pause", "Pause"),
    STOP("stop", "Stop"),
    REWIND("rewind", "Rew", true),
    FORWARD("forward", "FF", true),
    PREV("prev", "Prev"),
    NEXT("next", "Next"),
    RECORD("record", "Rec"),
    RED("red", "Red"),
    GREEN("green", "Green"),
    YELLOW("yellow", "Yellow"),
    BLUE("blue", "Blue"),
    // Smart TV / apps and extras (added in iteration 2; ids are persisted, never rename)
    NETFLIX("netflix", "Netflix"),
    PRIME_VIDEO("prime_video", "Prime Video"),
    YOUTUBE("youtube", "YouTube"),
    DISNEY_PLUS("disney_plus", "Disney+"),
    SETTINGS("settings", "Settings"),
    Q_MENU("q_menu", "Q.Menu"),
    APPS("apps", "Apps"),
    CH_LIST("ch_list", "Ch list"),
    FAVORITES("favorites", "Fav"),
    SUBTITLE("subtitle", "Subtitles"),
    TEXT("text", "Text"),
    ASPECT("aspect", "Aspect"),
    SLEEP("sleep", "Sleep"),
    // A/C and fan (experimental)
    TEMP_UP("temp_up", "Temp +", true),
    TEMP_DOWN("temp_down", "Temp -", true),
    MODE("mode", "Mode"),
    FAN_SPEED("fan_speed", "Fan"),
    SWING("swing", "Swing"),
    TIMER("timer", "Timer");

    companion object {
        private val byId = values().associateBy { it.id }
        fun fromId(id: String?): StdKey? = if (id == null) null else byId[id]
        val digits: List<StdKey> = listOf(NUM_0, NUM_1, NUM_2, NUM_3, NUM_4, NUM_5, NUM_6, NUM_7, NUM_8, NUM_9)
    }
}
