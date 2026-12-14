package io.areche.portfwd

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PythonBridgeInstrumentedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun ensurePython(): PyObject {
        synchronized(Python::class.java) {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(context.applicationContext))
            }
        }
        return Python.getInstance().getModule("portfwd_android.bridge")
    }

    private fun execute(code: String) {
        val builtins = Python.getInstance().getModule("builtins")
        val scope = builtins.callAttr("dict")
        builtins.callAttr("exec", code, scope)
    }

    @Test
    fun bridgeStartsAndValidatesInput() {
        val module = ensurePython()
        val init = module.callAttr("init", context.filesDir.absolutePath)
            .toJava(String::class.java)
        assertTrue(init, init.contains("\"ok\":true"))
        val result = module.callAttr(
            "validate_config",
            "ab".repeat(16),
            """[{"name":"echo","local_port":2222,"protocol":"tcp","password":"secret"}]""",
            "",
        ).toJava(String::class.java)
        assertTrue(result.contains("\"ok\":true"))
        assertTrue(result.contains("\"echo\""))
        val rejected = module.callAttr(
            "validate_config",
            "not-a-hash",
            """[{"name":"echo","local_port":2222,"protocol":"tcp","password":"secret"}]""",
            "",
        ).toJava(String::class.java)
        assertTrue(rejected.contains("\"ok\":false"))
        assertTrue(rejected.contains("\"hash\""))
    }

    @Test
    fun stampingUsesAndroidWorkersAndReapsChildren() {
        ensurePython().callAttr("init", context.filesDir.absolutePath)
        execute(
            """
            import multiprocessing
            import os
            import sys
            import RNS
            import RNS.Stamps
            assert RNS.vendor.platformutils.is_android(), "Not the Android RNS dispatcher"
            material = os.urandom(32)
            selected = []
            def observe(frame, event, arg):
                if event == "call" and frame.f_code is RNS.Stamps.job_android_persistent.__code__:
                    selected.append(True)
                    sys.setprofile(None)
            sys.setprofile(observe)
            try:
                stamp, value = RNS.Stamps.generate_stamp(material, 8.5)
            finally:
                sys.setprofile(None)
            assert selected, "Stock Android persistent worker was not selected"
            assert isinstance(stamp, bytes) and len(stamp) == 32
            workblock = RNS.Stamps.stamp_workblock(material)
            assert RNS.Stamps.stamp_valid(stamp, 8.5, workblock)
            assert value >= 8.5
            assert not RNS.Stamps.active_jobs, "Stamp job was not released"
            assert not multiprocessing.active_children(), "Stamp child process leaked"
            """.trimIndent()
        )
        val probe = Python.getInstance().getModule("multiprocessing")
        assertNotNull(probe)
        val children = probe.callAttr("active_children")
        assertTrue(children.callAttr("__len__").toJava(Int::class.java) == 0)
    }

    @Test
    fun preflightFailureDoesNotConstructReticulum() {
        ensurePython().callAttr("init", context.filesDir.absolutePath)
        execute(
            """
            import socket
            import tempfile
            from portfwd_android.engine import Engine, EngineError
            probe = socket.socket()
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
            probe.close()
            home = tempfile.mkdtemp(prefix="portfwd-preflight-")
            engine = Engine(
                rns_dir=home + "/rns",
                config_dir=home,
                shared_port=port,
                control_port=port + 1,
                require_shared=True,
            )
            engine.start()
            assert engine.snapshot()["transport"]["state"] == "unavailable"
            try:
                engine.connect(
                    "ab" * 16,
                    [{"name": "echo", "local_port": 0, "protocol": "tcp", "password": "x"}],
                )
            except EngineError as error:
                assert error.code == "shared_instance", error.code
            else:
                raise AssertionError("connect unexpectedly succeeded")
            assert engine._rns is None, "Failed preflight constructed Reticulum"
            """.trimIndent()
        )
        assertFalse(Python.getInstance().getModule("portfwd_android.bridge") == null)
    }
}
