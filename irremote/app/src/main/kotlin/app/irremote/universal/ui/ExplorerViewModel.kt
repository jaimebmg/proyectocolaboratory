package app.irremote.universal.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.irremote.core.explore.AssignTarget
import app.irremote.core.explore.CommandExplorer
import app.irremote.core.explore.ReactionCandidate
import app.irremote.core.explore.ReactionCandidates
import app.irremote.core.explore.SendHistory
import app.irremote.core.explore.SweepMode
import app.irremote.core.explore.SweepSpec
import app.irremote.core.explore.SweepState
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.NumberParser
import app.irremote.core.model.AppSettings
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.DeviceType
import app.irremote.core.model.StdKey
import app.irremote.universal.AppContainer
import app.irremote.universal.R
import app.irremote.universal.domain.SendResult
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/** One command the user assigned during the session. */
class AssignedItem(val action: ButtonAction.Protocol, val target: AssignTarget, val replaced: Boolean)

/**
 * State of the command explorer. Lives in a ViewModel so rotation does not interrupt or lose a sweep; it is
 * paused whenever the screen is not in the foreground ([pause]) and never transmits from the background.
 */
class ExplorerViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository
    private val sender = container.sender

    val hasEmitter: Boolean get() = container.transmitter.hasEmitter

    var deviceId by mutableStateOf("")
        private set
    var deviceType by mutableStateOf(DeviceType.TV)
        private set
    var presetKey by mutableStateOf<StdKey?>(null)
        private set

    // Form (kept as text so partially typed values survive)
    var protocol by mutableStateOf(IrProtocol.NEC)
        private set
    var mode by mutableStateOf(SweepMode.COMMANDS)
        private set
    var fixedText by mutableStateOf("0")
    var fromText by mutableStateOf("0")
    var toText by mutableStateOf("255")
    var intervalMs by mutableIntStateOf(SweepSpec.DEFAULT_INTERVAL_MS)

    // Sweep
    var sweep by mutableStateOf<SweepState?>(null)
        private set
    var running by mutableStateOf(false)
        private set
    var finished by mutableStateOf(false)
        private set
    var assignOpen by mutableStateOf(false)
        private set
    val assigned = mutableStateListOf<AssignedItem>()

    /** Last commands transmitted by the sweep (device lag: the one that reacted is often not the last). */
    var history by mutableStateOf(SendHistory())
        private set

    /** Candidates shown by the assign dialog (newest first) and the one currently selected. */
    var candidates by mutableStateOf<List<ReactionCandidate>>(emptyList())
        private set
    var selected by mutableIntStateOf(0)
        private set

    /** Remembered setting: how many commands the device usually lags behind (0..3). */
    var reactionSteps by mutableIntStateOf(AppSettings.DEFAULT_REACTION_STEPS)
        private set

    /** The command just assigned, while the user decides between "Probar ahora" and "Seguir". */
    var justAssigned by mutableStateOf<AssignedItem?>(null)
        private set

    val events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)

    private var initialized = false
    private var job: Job? = null

    /** First call fills the form from the device (its protocol/address, else its profile, else NEC); later calls do nothing. */
    fun init(id: String, key: StdKey?) {
        if (initialized) return
        val device = repository.data.value.devices.firstOrNull { it.id == id } ?: return
        initialized = true
        reactionSteps = repository.data.value.settings.explorerReactionSteps
        deviceId = id
        deviceType = device.type
        presetKey = key
        val s = CommandExplorer.defaultSpec(device)
        protocol = s.protocol
        fixedText = "0x" + Integer.toHexString(s.fixed).uppercase()
        fromText = s.from.toString()
        toText = s.to.toString()
        intervalMs = s.intervalMs
    }

    // ---- form --------------------------------------------------------------------------

    /** The spec described by the form, or null (with [specProblem]) when a field is not a valid number. */
    val spec: SweepSpec?
        get() {
            val f = NumberParser.parse(fixedText)
            val a = NumberParser.parse(fromText)
            val b = NumberParser.parse(toText)
            if (f == null || a == null || b == null) return null
            return SweepSpec(protocol, mode, f, a, b, intervalMs)
        }

    val specProblem: String?
        get() = spec?.validate() ?: if (spec == null) "not a number" else null

    fun updateReactionSteps(n: Int) {
        val v = n.coerceIn(0, AppSettings.MAX_REACTION_STEPS)
        reactionSteps = v
        repository.update { it.copy(settings = it.settings.copy(explorerReactionSteps = v).sanitized()) }
    }

    fun chooseProtocol(p: IrProtocol) {
        val current = spec ?: SweepSpec(protocol, mode, 0)
        val s = CommandExplorer.withProtocol(current, p)
        protocol = p
        fixedText = "0x" + Integer.toHexString(s.fixed).uppercase()
        fromText = s.from.toString()
        toText = s.to.toString()
    }

    fun chooseMode(m: SweepMode) {
        mode = m
        val current = spec ?: return
        val s = CommandExplorer.withProtocol(current.copy(mode = m), protocol)
        fromText = s.from.toString()
        toText = s.to.toString()
        fixedText = "0x" + Integer.toHexString(s.fixed).uppercase()
    }

    // ---- sweep -------------------------------------------------------------------------

    /** Starts a sweep with the form's parameters and begins transmitting. */
    fun start() {
        val s = spec ?: return
        if (s.validate() != null || !hasEmitter) return
        stopJob()
        finished = false
        sweep = SweepState.start(s)
        play()
    }

    /** Back to the form (stops transmitting). */
    fun editParameters() {
        stopJob()
        sweep = null
        finished = false
        justAssigned = null
        history = SendHistory()
    }

    /** Starts or resumes the automatic sweep from the current command (which is sent again first). */
    fun play() {
        val st = sweep ?: return
        if (running) return
        if (!hasEmitter) { emit(R.string.msg_no_emitter); return }
        finished = false
        justAssigned = null
        stopJob()
        running = true
        val j = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val me = coroutineContext[Job]
            try {
                var cur = st
                while (true) {
                    sweep = cur
                    val r = sender.tap(deviceId, cur.action)
                    if (r !is SendResult.Ok) { report(r); break }
                    history = history.add(cur.action, nowMs())
                    delay(cur.spec.intervalMs.toLong())
                    if (!cur.hasNext) { finished = true; break }
                    cur = cur.next()
                }
            } finally {
                // A newer job may already own the state (pause + play in quick succession).
                if (job === me) running = false
            }
        }
        job = j
        j.start()
    }

    /** Pauses (also called when the app leaves the foreground or the screen closes). */
    fun pause() {
        stopJob()
    }

    fun togglePlay() = if (running) pause() else play()

    fun next() = moveTo { it.next() }
    fun previous() = moveTo { it.previous() }

    fun jump(text: String): Boolean {
        val v = NumberParser.parse(text) ?: return false
        moveTo { it.jumpTo(v) }
        return true
    }

    /** Pauses, moves and sends the new current command once. */
    private fun moveTo(f: (SweepState) -> SweepState) {
        val st = sweep ?: return
        stopJob()
        finished = false
        val n = f(st)
        sweep = n
        justAssigned = null
        sendOnce(n)
    }

    /** Re-sends the current command. */
    fun repeatCurrent() {
        val st = sweep ?: return
        stopJob()
        sendOnce(st)
    }

    private fun sendOnce(st: SweepState) = sendAction(st.action, record = true)

    /** Transmits [action] once; only sweep commands are [record]ed, confirmations of candidates are not. */
    private fun sendAction(action: ButtonAction.Protocol, record: Boolean) {
        if (!hasEmitter) { emit(R.string.msg_no_emitter); return }
        job = viewModelScope.launch {
            val r = sender.tap(deviceId, action)
            if (r is SendResult.Ok && record) history = history.add(action, nowMs())
            report(r)
        }
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    private fun stopJob() {
        job?.cancel()
        job = null
        running = false
    }

    // ---- assignment --------------------------------------------------------------------

    /**
     * "That one reacted": stops the sweep, builds the candidate list from the history (the device may have reacted
     * to an earlier command), preselects the one suggested by [reactionSteps], opens the assignment dialog and
     * transmits the preselected candidate again as a confirmation.
     */
    fun reacted() {
        val st = sweep ?: return
        stopJob()
        justAssigned = null
        candidates = ReactionCandidates.build(history, nowMs(), st.action)
        selected = ReactionCandidates.defaultIndex(candidates, reactionSteps)
        assignOpen = true
        candidates.getOrNull(selected)?.let { sendAction(it.action, record = false) }
    }

    /** Selects candidate [index] and transmits it again ("is this the one?"). */
    fun selectCandidate(index: Int) {
        val c = candidates.getOrNull(index) ?: return
        selected = index
        stopJob()
        sendAction(c.action, record = false)
    }

    /** Sends the selected candidate again. */
    fun testSelected() = selectCandidate(selected)

    /** "Probar ahora" after an assignment: sends the code that was just stored. */
    fun testJustAssigned() {
        val a = justAssigned ?: return
        stopJob()
        sendAction(a.action, record = false)
    }

    /** "Seguir": hides the confirmation card and resumes the sweep from the next command. */
    fun continueSweep() {
        justAssigned = null
        play()
    }

    fun dismissJustAssigned() {
        justAssigned = null
    }

    fun dismissAssign() {
        assignOpen = false
    }

    /**
     * Stores the current command on the device (creating or replacing the button, never duplicating a key) and
     * moves to the next command, paused, so the sweep can go on from there.
     */
    fun assign(target: AssignTarget) {
        val st = sweep ?: return
        val action = candidates.getOrNull(selected)?.action ?: st.action
        var replaced = false
        var ok = false
        repository.update { data ->
            val device = data.devices.firstOrNull { it.id == deviceId } ?: return@update data
            val res = try {
                CommandExplorer.assign(device, target, action)
            } catch (e: IllegalArgumentException) {
                return@update data
            }
            ok = true
            replaced = res.replaced
            data.copy(devices = data.devices.map { if (it.id == deviceId) res.device else it })
        }
        assignOpen = false
        if (!ok) {
            emit(R.string.explorer_assign_failed)
            return
        }
        val item = AssignedItem(action, target, replaced)
        assigned.add(item)
        justAssigned = item
        emit(if (replaced) R.string.explorer_replaced else R.string.explorer_saved)
        sweep = st.next()
    }

    private fun report(result: SendResult) {
        when (result) {
            is SendResult.Ok -> Unit
            is SendResult.NoEmitter -> emit(R.string.msg_no_emitter)
            is SendResult.Invalid -> emit(R.string.msg_invalid_code, result.reason)
            is SendResult.Failed -> emit(R.string.msg_send_failed, result.reason)
        }
    }

    private fun emit(res: Int, vararg args: String) {
        events.tryEmit(UiEvent(res, args.toList()))
    }

    override fun onCleared() {
        stopJob()
    }
}
