package io.areche.portfwd

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import io.areche.portfwd.service.PortfwdService
import io.areche.portfwd.service.StopSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class EngineHost(val context: Context) {
    private val appContext: Context = context
    private val ioDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "portfwd-bridge").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val pythonStarted = AtomicBoolean(false)
    private var bridgeModule: PyObject? = null
    private var started = false
    private var pollJob: Job? = null

    private var pendingSession: PendingSession? = null
    private var sessionSaved = false
    private var terminalErrorHandled = false
    private var notificationActive = false
    private var notificationText: String? = null
    private var logEvents = ArrayDeque<EngineEvent>()
    private var lastSnapshot = EngineSnapshot()

    fun start() {
        if (started) return
        started = true
        pollJob = scope.launch { runLoop() }
    }

    private suspend fun runLoop() {
        try {
            val module = ensurePython()
            val initResult = parseResult(call(module, "init", appContext.filesDir.absolutePath))
            if (!initResult.ok) {
                _state.value = _state.value.copy(
                    initialized = true,
                    bootstrapError = initResult.error,
                )
                return
            }
            val profilesResult = parseResult(call(module, "profiles"))
            val initialProfiles = profilesResult.profiles ?: emptyList()
            _state.value = _state.value.copy(
                initialized = true,
                profiles = initialProfiles,
            )
            pollOnce(module)
            val startResult = parseResult(call(module, "start_engine"))
            if (!startResult.ok) {
                _state.value = _state.value.copy(bootstrapError = startResult.error)
            }
            _state.value = _state.value.copy(engineStarted = true)

            while (true) {
                if (StopSignal.consume()) {
                    handleStopFromNotification(module)
                }
                pollOnce(module)
                delay(POLL_INTERVAL_MS)
            }
        } catch (error: Throwable) {
            Log.e(TAG, "bridge loop failed", error)
            _state.value = _state.value.copy(
                initialized = true,
                engineStarted = true,
                bootstrapError = BridgeError(
                    code = "internal",
                    message = "${error.javaClass.simpleName}: ${error.message}",
                ),
            )
        }
    }

    private fun ensurePython(): PyObject {
        if (!pythonStarted.get()) {
            synchronized(Python::class.java) {
                if (!Python.isStarted()) {
                    Python.start(AndroidPlatform(appContext.applicationContext))
                }
                pythonStarted.set(true)
                bridgeModule = Python.getInstance().getModule("portfwd_android.bridge")
            }
        }
        return bridgeModule ?: Python.getInstance().getModule("portfwd_android.bridge")
    }

    internal fun setStateForTest(value: UiState) {
        _state.value = value
    }

    private fun call(module: PyObject, method: String, vararg args: Any?): String {
        val result = module.callAttr(method, *args)
        return result.toJava(String::class.java)
    }

    private fun parseResult(text: String): BridgeResult =
        PortfwdJson.decodeFromString<BridgeResult>(text)

    private fun parsePoll(text: String): PollResponse =
        PortfwdJson.decodeFromString<PollResponse>(text)

    private fun pollOnce(module: PyObject) {
        val response = try {
            parsePoll(call(module, "poll"))
        } catch (error: Throwable) {
            Log.e(TAG, "poll failed", error)
            return
        }
        var current = _state.value
        val events = response.events
        val log = logEvents
        var listing = current.listing
        var listResult = current.listResult
        var probing = current.probing
        var probeResult = current.probeResult
        var nextLog = current.logEvents
        val appended = ArrayList<EngineEvent>()
        for (event in events) {
            when (event.type) {
                "list_result" -> {
                    listing = false
                    listResult = event
                }
                "probe_result" -> {
                    probing = false
                    probeResult = event
                }
                else -> {
                    if (event.type in LOG_EVENT_TYPES) appended.add(event)
                }
            }
        }
        if (appended.isNotEmpty()) {
            for (event in appended) {
                log.addLast(event)
                while (log.size > LOG_LIMIT) log.removeFirst()
            }
            nextLog = log.toList()
        }

        var snapshot = response.snapshot
        var profiles = current.profiles
        var savedProfileId = current.savedProfileId
        var serviceUnavailable = current.serviceUnavailable
        var terminalError = current.terminalError

        val session = snapshot.session
        if (session.state == "error" && !terminalErrorHandled) {
            terminalErrorHandled = true
            terminalError = BridgeError(
                code = session.error_code ?: "internal",
                field = null,
                message = session.error,
                params = session.error_params,
            )
            pendingSession = null
            call(module, "stop")
        } else if (session.state == "listening" && !sessionSaved && pendingSession != null) {
            val request = pendingSession!!
            val result = parseResult(
                call(
                    module,
                    "save_profile",
                    request.hash,
                    request.label,
                    PortfwdJson.encodeToString(request.forwards),
                    request.listPassword,
                    request.identify,
                    request.stampMode,
                    request.stampCost?.let { UiText.formatCost(it) } ?: "",
                )
            )
            if (result.ok) {
                sessionSaved = true
                result.profiles?.let { profiles = it }
                savedProfileId = result.profile?.id ?: savedProfileId
            }
        }

        lastSnapshot = snapshot
        current = current.copy(
            snapshot = snapshot,
            profiles = profiles,
            logEvents = nextLog,
            terminalError = terminalError,
            listing = listing,
            listResult = listResult,
            probing = probing,
            probeResult = probeResult,
            savedProfileId = savedProfileId,
            serviceUnavailable = serviceUnavailable,
        )
        _state.value = current
        syncNotification(snapshot, profiles)
    }

    private fun handleStopFromNotification(module: PyObject) {
        try {
            call(module, "stop")
            pendingSession = null
            sessionSaved = false
            terminalErrorHandled = false
            _state.value = _state.value.copy(
                terminalError = null,
                logEvents = emptyList(),
            )
            logEvents.clear()
        } catch (error: Throwable) {
            Log.e(TAG, "notification stop failed", error)
        }
    }

    private fun isSessionActive(snapshot: EngineSnapshot): Boolean {
        val session = snapshot.session
        return session.wanted || session.state in ACTIVE_STATES
    }

    private fun syncNotification(snapshot: EngineSnapshot, profiles: List<Profile>) {
        val active = isSessionActive(snapshot)
        if (!active) {
            if (notificationActive) {
                mainHandler.post {
                    notificationActive = false
                    notificationText = null
                    PortfwdService.stop(appContext)
                }
            }
            return
        }
        val session = snapshot.session
        val localized = LocaleHelper.localizedContext(appContext)
        val title = localized.getString(R.string.session_notification_title)
        val stopLabel = localized.getString(R.string.session_notification_stop)
        val text = when (session.state) {
            "listening" -> localized.getString(
                R.string.session_notification_listening,
                snapshot.forwards.size,
            )
            "reconnecting" -> localized.getString(R.string.session_notification_reconnecting)
            else -> localized.getString(R.string.session_notification_connecting)
        }
        if (notificationActive && notificationText == text) return
        val wasActive = notificationActive
        mainHandler.post {
            if (!isSessionActive(lastSnapshot) && active) {
                return@post
            }
            val ok = if (!wasActive) {
                PortfwdService.start(appContext, title, text, stopLabel)
            } else {
                PortfwdService.update(appContext, title, text, stopLabel)
            }
            if (!ok && wasActive) {
                PortfwdService.start(appContext, title, text, stopLabel)
            }
            val updatedText = if (ok) text else null
            notificationActive = if (ok) true else PortfwdService.isRunning()
            notificationText = updatedText
            if (!ok) {
                _state.value = _state.value.copy(serviceUnavailable = true)
            } else if (_state.value.serviceUnavailable) {
                _state.value = _state.value.copy(serviceUnavailable = false)
            }
        }
    }

    fun refreshLocalization() {
        val snapshot = lastSnapshot
        val profiles = _state.value.profiles
        if (!isSessionActive(snapshot)) return
        notificationText = null
        syncNotification(snapshot, profiles)
    }

    private suspend fun <T> onBridge(block: (PyObject) -> T): T = withContext(ioDispatcher) {
        block(ensurePython())
    }

    suspend fun validateConfig(hash: String, forwards: List<ForwardConfig>, listPassword: String): BridgeResult =
        onBridge { module ->
            parseResult(
                call(
                    module,
                    "validate_config",
                    hash,
                    PortfwdJson.encodeToString(forwards),
                    listPassword,
                )
            )
        }

    suspend fun validateStampConfig(mode: String, cost: String): BridgeResult =
        onBridge { module -> parseResult(call(module, "validate_stamp_config", mode, cost)) }

    suspend fun validateForward(
        name: String,
        port: String,
        protocol: String,
        public: Boolean,
        password: String,
        forwards: List<ForwardConfig>,
        index: Int,
    ): BridgeResult = onBridge { module ->
        parseResult(
            call(
                module,
                "validate_forward",
                name,
                port,
                protocol,
                public,
                password,
                PortfwdJson.encodeToString(forwards),
                index,
            )
        )
    }

    suspend fun saveProfile(
        hash: String,
        label: String,
        forwards: List<ForwardConfig>,
        listPassword: String,
        identify: Boolean,
        stampMode: String,
        stampCost: String,
    ): BridgeResult = onBridge { module ->
        val result = parseResult(
            call(
                module,
                "save_profile",
                hash,
                label,
                PortfwdJson.encodeToString(forwards),
                listPassword,
                identify,
                stampMode,
                stampCost,
            )
        )
        if (result.ok) {
            _state.value = _state.value.copy(
                profiles = result.profiles ?: _state.value.profiles,
                savedProfileId = result.profile?.id ?: _state.value.savedProfileId,
            )
        }
        result
    }

    suspend fun deleteProfile(profileId: String): BridgeResult = onBridge { module ->
        val result = parseResult(call(module, "delete_profile", profileId))
        if (result.ok) {
            _state.value = _state.value.copy(
                profiles = result.profiles ?: _state.value.profiles,
                savedProfileId = null,
            )
        }
        result
    }

    suspend fun identityHash(): BridgeResult = onBridge { module ->
        parseResult(call(module, "identity_hash"))
    }

    suspend fun connect(
        hash: String,
        label: String,
        forwards: List<ForwardConfig>,
        listPassword: String,
        identify: Boolean,
        stampMode: String,
        stampCost: String,
    ): BridgeResult = onBridge { module ->
        val result = parseResult(
            call(
                module,
                "connect",
                hash,
                PortfwdJson.encodeToString(forwards),
                listPassword,
                identify,
                stampMode,
                stampCost,
            )
        )
        if (result.ok) {
            pendingSession = PendingSession(
                label = label,
                hash = hash.trim().lowercase(),
                forwards = forwards,
                listPassword = listPassword,
                identify = identify,
                stampMode = stampMode,
                stampCost = stampCost.toDoubleOrNull(),
            )
            sessionSaved = false
            terminalErrorHandled = false
            logEvents.clear()
            _state.value = _state.value.copy(
                terminalError = null,
                logEvents = emptyList(),
                savedProfileId = _state.value.savedProfileId,
            )
            pollOnce(module)
        }
        result
    }

    suspend fun stopSession(): BridgeResult = onBridge { module ->
        val result = parseResult(call(module, "stop"))
        pendingSession = null
        sessionSaved = false
        terminalErrorHandled = false
        logEvents.clear()
        _state.value = _state.value.copy(
            terminalError = null,
            logEvents = emptyList(),
        )
        if (result.ok) pollOnce(module)
        result
    }

    suspend fun listServices(
        hash: String,
        listPassword: String,
        stampMode: String,
        stampCost: String,
    ): BridgeResult = onBridge { module ->
        val result = parseResult(
            call(module, "list_services", hash, listPassword, stampMode, stampCost)
        )
        if (result.ok) {
            _state.value = _state.value.copy(listing = true, listResult = null)
        }
        result
    }

    suspend fun probeForward(
        hash: String,
        service: String,
        password: String?,
        identify: Boolean,
        stampMode: String,
        stampCost: String,
    ): BridgeResult = onBridge { module ->
        val result = parseResult(
            call(
                module,
                "probe",
                hash,
                service,
                password ?: "",
                identify,
                stampMode,
                stampCost,
            )
        )
        if (result.ok) {
            _state.value = _state.value.copy(probing = true, probeResult = null)
        }
        result
    }

    fun dismissListResult() {
        _state.value = _state.value.copy(listResult = null, listing = false)
    }

    fun dismissProbeResult() {
        _state.value = _state.value.copy(probeResult = null, probing = false)
    }

    fun clearTerminalError() {
        _state.value = _state.value.copy(terminalError = null)
    }

    fun acknowledgeSavedProfile() {
        _state.value = _state.value.copy(savedProfileId = null)
    }

    companion object {
        private const val TAG = "PORTFWD_BRIDGE"
        private const val POLL_INTERVAL_MS = 100L
        private const val LOG_LIMIT = 200
        private val ACTIVE_STATES = setOf(
            "resolving",
            "linking",
            "stamping",
            "probing",
            "listening",
            "reconnecting",
        )
        private val LOG_EVENT_TYPES = setOf(
            "stream_open",
            "stream_close",
            "stream_rejected",
            "datagrams_dropped",
            "stream_open_error",
            "session_retry",
            "link_lost",
            "link_refresh",
            "transport",
            "error",
            "log",
        )
    }
}
