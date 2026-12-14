package io.areche.portfwd

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

enum class StatusKind { INFO, ERROR, IDLE }

data class StatusMessage(val text: String, val kind: StatusKind = StatusKind.INFO)

class ConnectViewModel(
    private val host: EngineHost,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val context: Context get() = host.context

    private val _selectedProfileId = mutableStateOf(savedStateHandle.get<String>("selected_profile"))
    val selectedProfileId: String? get() = _selectedProfileId.value
    private val _label = mutableStateOf(savedStateHandle.get<String>("label") ?: "")
    val label: String get() = _label.value
    private val _hash = mutableStateOf(savedStateHandle.get<String>("hash") ?: "")
    val hash: String get() = _hash.value
    private val _listPassword = mutableStateOf(savedStateHandle.get<String>("list_password") ?: "")
    val listPassword: String get() = _listPassword.value
    private val _identify = mutableStateOf(savedStateHandle.get<Boolean>("identify") ?: false)
    val identify: Boolean get() = _identify.value
    private val _stampMode = mutableStateOf(savedStateHandle.get<String>("stamp_mode") ?: "auto")
    val stampMode: String get() = _stampMode.value
    private val _stampCost = mutableStateOf(savedStateHandle.get<String>("stamp_cost") ?: "")
    val stampCost: String get() = _stampCost.value
    private val _status = mutableStateOf<StatusMessage?>(null)
    val status: StatusMessage? get() = _status.value

    val forwards = mutableStateListOf<ForwardConfig>()

    private var formLoaded = savedStateHandle.get<Boolean>("form_loaded") ?: false
    private var lastSavedProfileId: String? = null
    private var wasActive = false

    init {
        val storedForwards = savedStateHandle.get<String>("forwards")
        if (!storedForwards.isNullOrBlank()) {
            runCatching {
                forwards.addAll(PortfwdJson.decodeFromString<List<ForwardConfig>>(storedForwards))
            }
        }
        viewModelScope.launch {
            host.state.collect { ui ->
                if (!formLoaded && ui.initialized) {
                    formLoaded = true
                    savedStateHandle["form_loaded"] = true
                    val savedId = ui.savedProfileId
                    val profile = ui.profiles.firstOrNull { it.id == savedId } ?: ui.profiles.firstOrNull()
                    if (profile != null) {
                        fill(profile)
                    } else {
                        _selectedProfileId.value = null
                    }
                } else if (ui.savedProfileId == null) {
                    lastSavedProfileId = null
                } else if (ui.savedProfileId != lastSavedProfileId) {
                    lastSavedProfileId = ui.savedProfileId
                    val savedId = ui.savedProfileId
                    val profile = ui.profiles.firstOrNull { it.id == savedId }
                    if (profile != null) {
                        _selectedProfileId.value = profile.id
                        savedStateHandle["selected_profile"] = profile.id
                        if (_label.value.isBlank()) setLabel(profile.label)
                        if (_hash.value.isBlank()) setHash(profile.hash)
                    }
                    host.acknowledgeSavedProfile()
                }

                val session = ui.snapshot.session
                val active = session.wanted || session.state in CONNECTING_STATES
                if (wasActive && !active && session.state == "idle") {
                    _status.value = StatusMessage(
                        UiText.s(context, R.string.connect_status_stopped),
                        StatusKind.IDLE,
                    )
                }
                wasActive = active
            }
        }
    }

    fun setLabel(value: String) {
        _label.value = value
        savedStateHandle["label"] = value
    }

    fun setHash(value: String) {
        _hash.value = value
        savedStateHandle["hash"] = value
    }

    fun setListPassword(value: String) {
        _listPassword.value = value
        savedStateHandle["list_password"] = value
    }

    fun setIdentify(value: Boolean) {
        _identify.value = value
        savedStateHandle["identify"] = value
    }

    fun setStampMode(value: String) {
        _stampMode.value = value
        savedStateHandle["stamp_mode"] = value
    }

    fun setStampCost(value: String) {
        _stampCost.value = value
        savedStateHandle["stamp_cost"] = value
    }

    private fun persistForwards() {
        savedStateHandle["forwards"] = PortfwdJson.encodeToString(forwards.toList())
    }

    private fun selectProfileId(id: String?) {
        _selectedProfileId.value = id
        if (id == null) savedStateHandle.remove<String>("selected_profile")
        else savedStateHandle["selected_profile"] = id
    }

    private fun fill(profile: Profile) {
        selectProfileId(profile.id)
        setLabel(profile.label)
        setHash(profile.hash)
        setListPassword(profile.list_password ?: "")
        setIdentify(profile.identify)
        setStampMode(profile.stamp_mode)
        setStampCost(UiText.formatNumber(profile.stamp_cost))
        forwards.clear()
        forwards.addAll(profile.forwards)
        persistForwards()
        _status.value = null
    }

    fun selectProfile(id: String) {
        val profile = host.state.value.profiles.firstOrNull { it.id == id } ?: return
        fill(profile)
    }

    fun newProfile() {
        selectProfileId(null)
        setLabel("")
        setHash("")
        setListPassword("")
        setIdentify(false)
        setStampMode("auto")
        setStampCost("")
        forwards.clear()
        persistForwards()
        _status.value = null
    }

    fun setForwards(values: List<ForwardConfig>) {
        forwards.clear()
        forwards.addAll(values)
        persistForwards()
    }

    private fun setStatus(text: String, kind: StatusKind) {
        _status.value = StatusMessage(text, kind)
    }

    private fun stampCostValue(): String = if (stampMode == "cost") stampCost else ""

    private suspend fun validatedConfig(): BridgeResult? {
        val result = host.validateConfig(hash, forwards.toList(), listPassword)
        if (!result.ok) {
            setStatus(UiText.errorText(context, result.error), StatusKind.ERROR)
            return null
        }
        return result
    }

    private suspend fun validatedStamp(): BridgeResult? {
        val result = host.validateStampConfig(stampMode, stampCostValue())
        if (!result.ok) {
            setStatus(UiText.errorText(context, result.error), StatusKind.ERROR)
            return null
        }
        return result
    }

    fun saveProfile() {
        viewModelScope.launch {
            val config = validatedConfig() ?: return@launch
            val stamp = validatedStamp() ?: return@launch
            val result = host.saveProfile(
                config.hash ?: hash,
                label,
                config.forwards ?: forwards.toList(),
                config.list_password ?: "",
                identify,
                stamp.mode ?: stampMode,
                UiText.formatCost(stamp.cost),
            )
            if (!result.ok) {
                setStatus(UiText.errorText(context, result.error), StatusKind.ERROR)
                return@launch
            }
            result.profile?.let { fill(it) }
            result.profile?.id?.let { selectProfileId(it) }
            host.acknowledgeSavedProfile()
            lastSavedProfileId = null
            setStatus(UiText.s(context, R.string.connect_status_saved), StatusKind.INFO)
        }
    }

    fun deleteProfile() {
        val profileId = selectedProfileId
        if (profileId == null) {
            setStatus(UiText.s(context, R.string.connect_profile_empty), StatusKind.ERROR)
            return
        }
        viewModelScope.launch {
            val result = host.deleteProfile(profileId)
            if (!result.ok) {
                setStatus(UiText.errorText(context, result.error), StatusKind.ERROR)
                return@launch
            }
            newProfile()
            setStatus(UiText.s(context, R.string.connect_status_deleted), StatusKind.INFO)
        }
    }

    fun connect() {
        if (forwards.isEmpty()) {
            setStatus(UiText.s(context, R.string.connect_status_need_forward), StatusKind.ERROR)
            return
        }
        host.clearTerminalError()
        viewModelScope.launch {
            val config = validatedConfig() ?: return@launch
            val stamp = validatedStamp() ?: return@launch
            val result = host.connect(
                config.hash ?: hash,
                label,
                config.forwards ?: forwards.toList(),
                config.list_password ?: "",
                identify,
                stamp.mode ?: stampMode,
                UiText.formatCost(stamp.cost),
            )
            if (!result.ok) {
                setStatus(UiText.errorText(context, result.error), StatusKind.ERROR)
            } else {
                _status.value = null
            }
        }
    }

    fun cancelConnection() {
        viewModelScope.launch {
            host.stopSession()
            setStatus(UiText.s(context, R.string.connect_status_stopped), StatusKind.IDLE)
        }
    }

    fun listServices() {
        viewModelScope.launch {
            val stamp = validatedStamp() ?: return@launch
            val result = host.listServices(
                hash,
                listPassword,
                stamp.mode ?: stampMode,
                UiText.formatCost(stamp.cost),
            )
            if (!result.ok) {
                setStatus(UiText.errorText(context, result.error), StatusKind.ERROR)
            } else {
                _status.value = null
            }
        }
    }

    fun probeForward(index: Int) {
        val forward = forwards.getOrNull(index) ?: return
        viewModelScope.launch {
            val result = host.probeForward(
                hash,
                forward.name,
                forward.password,
                identify,
                stampMode,
                stampCostValue(),
            )
            if (!result.ok) {
                setStatus(UiText.errorText(context, result.error), StatusKind.ERROR)
            }
        }
    }

    suspend fun validateForward(
        name: String,
        port: String,
        protocol: String,
        public: Boolean,
        password: String,
        index: Int?,
    ): BridgeResult = host.validateForward(
        name,
        port,
        protocol,
        public,
        password,
        forwards.toList(),
        index ?: -1,
    )

    fun saveForward(index: Int?, forward: ForwardConfig) {
        if (index == null) {
            forwards.add(forward)
        } else if (index in forwards.indices) {
            forwards[index] = forward
        }
        persistForwards()
    }

    fun removeForward(index: Int) {
        if (index in forwards.indices) {
            forwards.removeAt(index)
            persistForwards()
        }
    }

    fun showStatus(text: String, kind: StatusKind = StatusKind.ERROR) {
        _status.value = StatusMessage(text, kind)
    }

    suspend fun identityHash(): BridgeResult = host.identityHash()

    companion object {
        private val CONNECTING_STATES = setOf(
            "resolving",
            "linking",
            "stamping",
            "probing",
            "listening",
            "reconnecting",
        )
    }
}

class SessionViewModel(private val host: EngineHost) : ViewModel() {
    val state: StateFlow<UiState> = host.state

    fun stop() {
        viewModelScope.launch { host.stopSession() }
    }

    fun dismissListResult() = host.dismissListResult()

    fun dismissProbeResult() = host.dismissProbeResult()

    fun clearTerminalError() = host.clearTerminalError()
}
