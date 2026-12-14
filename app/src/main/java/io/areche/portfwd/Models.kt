package io.areche.portfwd

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

val PortfwdJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
    coerceInputValues = true
}

@Serializable
data class BridgeError(
    val code: String = "internal",
    val field: String? = null,
    val message: String? = null,
    val params: Map<String, JsonElement> = emptyMap(),
) {
    fun param(name: String): String? {
        val value = params[name] ?: return null
        return when (value) {
            is JsonPrimitive -> value.content
            else -> value.toString()
        }
    }
}

@Serializable
data class ForwardConfig(
    val name: String = "",
    val local_port: Int = 0,
    val protocol: String = "tcp",
    val password: String? = null,
)

@Serializable
data class Profile(
    val id: String = "",
    val label: String = "",
    val hash: String = "",
    val forwards: List<ForwardConfig> = emptyList(),
    val list_password: String? = null,
    val last_used: Double = 0.0,
    val identify: Boolean = false,
    val stamp_mode: String = "auto",
    val stamp_cost: Double? = null,
)

@Serializable
data class BridgeResult(
    val ok: Boolean = false,
    val error: BridgeError? = null,
    val profiles: List<Profile>? = null,
    val profile: Profile? = null,
    val hash: String? = null,
    val forwards: List<ForwardConfig>? = null,
    val list_password: String? = null,
    val mode: String? = null,
    val cost: Double? = null,
    val forward: ForwardConfig? = null,
)

@Serializable
data class Counters(
    val streams: Int = 0,
    val connections: Long = 0,
    val bytes_in: Long = 0,
    val bytes_out: Long = 0,
)

@Serializable
data class ForwardSnapshot(
    val name: String = "",
    val requested_port: Int = 0,
    val protocol: String = "tcp",
    val public: Boolean = false,
    val actual_port: Int? = null,
    val streams: Int = 0,
    val connections: Long = 0,
    val bytes_in: Long = 0,
    val bytes_out: Long = 0,
    val dropped: Long = 0,
    val ipv6: Boolean? = null,
    val degraded: Boolean = false,
    val last_error: String? = null,
)

@Serializable
data class TransportSnapshot(
    val shared_instance: Boolean = false,
    val state: String = "starting",
    val error: String? = null,
    val port: Int = 37428,
)

@Serializable
data class SessionSnapshot(
    val state: String = "idle",
    val wanted: Boolean = false,
    val retry_attempt: Int = 0,
    val retry_in: Double? = null,
    val error_code: String? = null,
    val error: String? = null,
    val error_params: Map<String, JsonElement> = emptyMap(),
    val link: Boolean = false,
    val server_hash: String? = null,
    val stamp_cost: Double? = null,
    val forwards: List<ForwardSnapshot> = emptyList(),
    val counters: Counters = Counters(),
)

@Serializable
data class AuxSnapshot(
    val busy: Boolean = false,
    val kind: String? = null,
)

@Serializable
data class EngineSnapshot(
    val transport: TransportSnapshot = TransportSnapshot(),
    val session: SessionSnapshot = SessionSnapshot(),
    val forwards: List<ForwardSnapshot> = emptyList(),
    val counters: Counters = Counters(),
    val last_error: String? = null,
    val aux: AuxSnapshot = AuxSnapshot(),
)

@Serializable
data class ServiceInfo(
    val name: String = "",
    val protocol: String = "tcp",
    val auth: Boolean? = null,
)

@Serializable
data class EngineEvent(
    val seq: Long = 0,
    val ts: Double = 0.0,
    val type: String = "",
    val state: String? = null,
    val retry_attempt: Int? = null,
    val retry_in: Double? = null,
    val attempt: Int? = null,
    val code: String? = null,
    val delay: Double? = null,
    val name: String? = null,
    val port: Int? = null,
    val reason: String? = null,
    val bytes_in: Long? = null,
    val bytes_out: Long? = null,
    val duration: Double? = null,
    val count: Int? = null,
    val error_code: String? = null,
    val message: String? = null,
    val level: String? = null,
    val source: String? = null,
    val ok: Boolean? = null,
    val services: List<ServiceInfo>? = null,
    val service: ServiceInfo? = null,
    val shared_instance: Boolean? = null,
)

@Serializable
data class PollResponse(
    val snapshot: EngineSnapshot = EngineSnapshot(),
    val events: List<EngineEvent> = emptyList(),
)

data class PendingSession(
    val label: String,
    val hash: String,
    val forwards: List<ForwardConfig>,
    val listPassword: String,
    val identify: Boolean,
    val stampMode: String,
    val stampCost: Double?,
)

data class UiState(
    val initialized: Boolean = false,
    val engineStarted: Boolean = false,
    val snapshot: EngineSnapshot = EngineSnapshot(),
    val profiles: List<Profile> = emptyList(),
    val logEvents: List<EngineEvent> = emptyList(),
    val terminalError: BridgeError? = null,
    val listing: Boolean = false,
    val listResult: EngineEvent? = null,
    val probing: Boolean = false,
    val probeResult: EngineEvent? = null,
    val savedProfileId: String? = null,
    val serviceUnavailable: Boolean = false,
    val bootstrapError: BridgeError? = null,
)
