package io.areche.portfwd.service

import java.util.concurrent.atomic.AtomicBoolean

/** One-shot stop flag shared between the notification receiver and EngineHost. */
object StopSignal {
    private val pending = AtomicBoolean(false)

    fun request() {
        pending.set(true)
    }

    fun consume(): Boolean = pending.getAndSet(false)

    fun reset() {
        pending.set(false)
    }
}
