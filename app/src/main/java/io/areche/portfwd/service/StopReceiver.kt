package io.areche.portfwd.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Notification stop action: only signals the runtime, never performs I/O. */
class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        StopSignal.request()
    }
}
