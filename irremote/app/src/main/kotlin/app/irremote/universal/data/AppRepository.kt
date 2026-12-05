package app.irremote.universal.data

import app.irremote.core.model.AppData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** In-memory source of truth backed by [JsonFileStore]. */
class AppRepository(
    private val store: JsonFileStore,
    private val scope: CoroutineScope,
) {
    private val state = MutableStateFlow(AppData())
    private val loadedState = MutableStateFlow(false)
    private val saveMutex = Mutex()

    val data: StateFlow<AppData> = state.asStateFlow()
    val loaded: StateFlow<Boolean> = loadedState.asStateFlow()

    /** Loads from disk once; later calls are no-ops. */
    suspend fun load() {
        if (loadedState.value) return
        val fromDisk = withContext(Dispatchers.IO) { store.load() }
        state.value = fromDisk
        loadedState.value = true
    }

    /** Applies [transform] atomically and persists the result asynchronously. */
    fun update(transform: (AppData) -> AppData) {
        state.update(transform)
        persist()
    }

    /** Replaces everything (restore from backup). */
    fun replace(newData: AppData) = update { newData }

    private fun persist() {
        scope.launch(Dispatchers.IO) {
            saveMutex.withLock {
                // Always write the latest snapshot, whatever order the writers run in.
                try {
                    store.save(state.value)
                } catch (e: Exception) {
                    // Disk full / IO error: the in-memory state stays valid; next change retries.
                }
            }
        }
    }
}
