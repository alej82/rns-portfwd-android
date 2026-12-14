package io.areche.portfwd

import android.content.Context
import androidx.annotation.StringRes

object UiText {
    private const val MAX_STAMP = "16"

    fun errorText(
        context: Context,
        code: String?,
        field: String? = null,
        message: String? = null,
        params: Map<String, String> = emptyMap(),
    ): String {
        val resolvedCode = code ?: "internal"
        if (resolvedCode == "config" && field != null) {
            when (field) {
                "hash" -> return s(context, R.string.error_hash)
                "name" -> return s(context, R.string.error_name)
                "port" -> return s(context, R.string.error_port)
                "protocol" -> return s(context, R.string.error_protocol)
                "password" -> return s(context, R.string.error_password)
                "duplicates" -> return s(context, R.string.error_duplicates)
                "duplicate" -> return s(context, R.string.editor_error_duplicate)
                "forwards" -> return s(context, R.string.connect_status_need_forward)
                "stamp_mode" -> return s(context, R.string.error_stamp_mode)
                "stamp_cost" -> return s(context, R.string.error_stamp_cost, MAX_STAMP)
            }
        }
        return when (resolvedCode) {
            "config" -> s(context, R.string.error_config, message ?: resolvedCode)
            "busy" -> s(context, R.string.error_busy)
            "shared_instance" -> s(context, R.string.error_shared_instance)
            "no_path" -> s(context, R.string.error_no_path)
            "link_failed" -> s(context, R.string.error_link_failed)
            "auth" -> s(context, R.string.error_auth)
            "version" -> s(context, R.string.error_version)
            "port_in_use" -> s(context, R.string.error_port_in_use, params["port"] ?: "?")
            "low_port" -> s(context, R.string.error_low_port)
            "list_disabled" -> s(context, R.string.error_list_disabled)
            "notification_permission" -> s(context, R.string.error_notification_permission)
            "bind_failed" -> s(context, R.string.error_bind_failed)
            "stream_limit" -> s(context, R.string.error_stream_limit)
            "backend" -> s(context, R.string.error_backend)
            "stamp_unsupported" -> s(context, R.string.error_stamp_unsupported)
            "identity_error" -> s(context, R.string.error_identity_error)
            "protocol_mismatch" -> s(
                context,
                R.string.error_protocol_mismatch,
                params["service"] ?: "?",
                params["protocol"] ?: params["actual"] ?: "?",
                params["expected"] ?: "?",
            )
            "internal" -> s(context, R.string.error_internal, message ?: resolvedCode)
            else -> s(context, R.string.error_unknown, resolvedCode)
        }
    }

    fun errorText(context: Context, error: BridgeError?): String {
        if (error == null) return s(context, R.string.error_internal, "unknown")
        val params = error.params.mapValues { (_, value) -> value.toString().trim('"') }
        return errorText(context, error.code, error.field, error.message, params)
    }

    fun forwardEditorError(context: Context, error: BridgeError): String {
        return when {
            error.code == "config" && error.field == "name" -> s(context, R.string.editor_error_name)
            error.code == "config" && error.field == "port" -> s(context, R.string.editor_error_port)
            error.code == "config" && error.field == "password" -> s(context, R.string.editor_error_password)
            error.code == "config" && error.field == "duplicate" -> s(context, R.string.editor_error_duplicate)
            else -> errorText(context, error)
        }
    }

    fun stateText(context: Context, state: String?, stampCost: Double?): String {
        return when (state) {
            "stamping" -> s(context, R.string.session_state_stamping, formatNumber(stampCost))
            "resolving" -> s(context, R.string.session_state_resolving)
            "linking" -> s(context, R.string.session_state_linking)
            "probing" -> s(context, R.string.session_state_probing)
            "listening" -> s(context, R.string.session_state_listening)
            "reconnecting" -> s(context, R.string.session_state_reconnecting)
            "error" -> s(context, R.string.session_state_error)
            "idle", null -> s(context, R.string.session_state_idle)
            else -> state
        }
    }

    fun authLabel(context: Context, auth: Boolean?): String =
        if (auth == true) s(context, R.string.discovery_auth_yes) else s(context, R.string.discovery_auth_no)

    fun dropReason(context: Context, reason: String?): String {
        val key = when (reason) {
            "link unavailable", "link refresh", "link closed" -> R.string.log_drop_link
            "open timeout" -> R.string.log_drop_timeout
            else -> null
        }
        return if (key != null) s(context, key) else reason ?: ""
    }

    fun eventLine(context: Context, event: EngineEvent): String? {
        return when (event.type) {
            "stream_open" -> s(
                context,
                R.string.log_stream_open,
                event.name ?: "",
                event.port?.toString() ?: "",
            )
            "stream_close" -> s(
                context,
                R.string.log_stream_close,
                event.name ?: "",
                event.reason ?: "",
                event.bytes_in ?: 0L,
                event.bytes_out ?: 0L,
                formatNumber(event.duration),
            )
            "stream_rejected" -> s(
                context,
                R.string.log_stream_rejected,
                event.name ?: "",
                event.reason ?: "",
            )
            "datagrams_dropped" -> s(
                context,
                R.string.log_datagrams_dropped,
                event.count ?: 0,
                event.name ?: "",
                dropReason(context, event.reason),
            )
            "stream_open_error" -> s(
                context,
                R.string.log_stream_open_error,
                event.name ?: "",
                event.port?.toString() ?: "",
                errorText(context, event.error_code),
            )
            "session_retry" -> s(
                context,
                R.string.log_retry,
                event.attempt ?: 0,
                formatNumber(event.retry_in ?: event.delay),
                event.code ?: "",
            )
            "link_lost" -> s(context, R.string.log_link_lost)
            "link_refresh" -> s(context, R.string.log_link_refresh)
            "transport" -> s(context, R.string.log_transport, event.state ?: "")
            "error" -> s(
                context,
                R.string.log_error,
                errorText(context, event.code, message = event.message),
            )
            "log" -> event.message
            else -> null
        }
    }

    fun formatNumber(value: Double?): String {
        if (value == null) return ""
        val asLong = value.toLong()
        return if (value == asLong.toDouble()) asLong.toString() else value.toString()
    }

    fun formatCost(value: Double?): String = formatNumber(value)

    fun s(context: Context, @StringRes id: Int, vararg args: Any): String =
        LocaleHelper.getString(context, id, *args)
}
