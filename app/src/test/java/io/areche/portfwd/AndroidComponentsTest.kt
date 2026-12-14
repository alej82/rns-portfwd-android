package io.areche.portfwd

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import io.areche.portfwd.service.PortfwdService
import io.areche.portfwd.service.StopReceiver
import io.areche.portfwd.service.StopSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AndroidComponentsTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun manifestKeepsRequiredInvariants() {
        val packageManager = context.packageManager
        val packageInfo = packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_ACTIVITIES,
        )
        val applicationInfo = context.applicationInfo
        assertEquals(0, applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)

        val requested = packageInfo.requestedPermissions?.toSet() ?: emptySet()
        assertTrue(requested.contains("android.permission.INTERNET"))
        assertTrue(requested.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue(requested.contains("android.permission.WAKE_LOCK"))
        assertTrue(requested.contains("android.permission.POST_NOTIFICATIONS"))
        assertFalse(requested.any { it.contains("LOCATION") || it.contains("CAMERA") })

        val service = packageInfo.services?.firstOrNull {
            it.name == "io.areche.portfwd.service.PortfwdService"
        }
        assertNotNull(service)
        assertFalse(service!!.exported)
        assertTrue(
            service.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC != 0
        )

        val receiver = packageInfo.receivers?.firstOrNull {
            it.name == "io.areche.portfwd.service.StopReceiver"
        }
        assertNotNull(receiver)
        assertFalse(receiver!!.exported)

        val activity = packageInfo.activities?.firstOrNull {
            it.name == "io.areche.portfwd.MainActivity"
        }
        assertNotNull(activity)
        assertTrue(activity!!.exported)
    }

    @Test
    fun stopReceiverOnlySignalsTheFlag() {
        StopSignal.reset()
        StopReceiver().onReceive(context, Intent("io.areche.portfwd.action.STOP"))
        assertTrue(StopSignal.consume())
        assertFalse(StopSignal.consume())
        StopSignal.reset()
    }

    @Test
    fun serviceStartBuildsLocalizedForegroundIntent() {
        val started = PortfwdService.start(context, "Title", "Text", "Stop")
        assertTrue(started)
        val intent = shadowOf(context).nextStartedService
        assertNotNull(intent)
        assertEquals(PortfwdService::class.java.name, intent!!.component?.className)
        assertEquals("Title", intent.getStringExtra("title"))
        assertEquals("Text", intent.getStringExtra("text"))
        assertEquals("Stop", intent.getStringExtra("stop_label"))
    }

    @Test
    fun serviceStopTargetsTheService() {
        PortfwdService.stop(context)
        val stopped = shadowOf(context).nextStoppedService
        assertNotNull(stopped)
        assertEquals(PortfwdService::class.java.name, stopped.component?.className)
    }

    @Test
    fun serviceHandlesStartStopAndTaskRemovalWithoutCrashing() {
        val controller = Robolectric.buildService(PortfwdService::class.java).create()
        val service = controller.get()
        val start = Intent(context, PortfwdService::class.java).apply {
            action = "io.areche.portfwd.action.START"
            putExtra("title", "RNS Portfwd")
            putExtra("text", "Connecting…")
            putExtra("stop_label", "Stop")
        }
        assertEquals(
            android.app.Service.START_NOT_STICKY,
            service.onStartCommand(start, 0, 1),
        )
        controller.destroy()
    }

    @Test
    fun updateWithoutInstanceReturnsFalse() {
        assertFalse(PortfwdService.update(context, "T", "X", "Stop"))
    }
}
