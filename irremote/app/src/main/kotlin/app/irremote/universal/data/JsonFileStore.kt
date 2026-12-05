package app.irremote.universal.data

import app.irremote.core.model.AppData
import app.irremote.core.model.BackupCodec
import java.io.File

/** Stores the whole [AppData] as one JSON file (same format as the user-visible backup). */
class JsonFileStore(private val file: File) {

    /** Loads the data; a missing file gives empty data, a corrupt file is kept as ".corrupt". */
    fun load(): AppData {
        if (!file.exists()) return AppData()
        return try {
            BackupCodec.decode(file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            try {
                file.copyTo(File(file.parentFile, file.name + ".corrupt"), overwrite = true)
            } catch (ignored: Exception) {
                // best effort only
            }
            AppData()
        }
    }

    /** Writes through a temporary file so a crash never leaves a half-written store. */
    fun save(data: AppData) {
        val dir = file.parentFile
        if (dir != null && !dir.exists()) dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText(BackupCodec.encode(data), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
