package io.areche.portfwd

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import io.areche.portfwd.ui.navigationTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ViewModelAndNavigationTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var host: EngineHost

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        host = EngineHost(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun profile(id: String, label: String, hash: String, forward: ForwardConfig) = Profile(
        id = id,
        label = label,
        hash = hash,
        forwards = listOf(forward),
        list_password = "list-secret",
        last_used = 10.0,
        identify = true,
        stamp_mode = "cost",
        stamp_cost = 6.0,
    )

    @Test
    fun freshFormLoadsFirstSavedProfile() {
        val handle = SavedStateHandle()
        val vm = ConnectViewModel(host, handle)
        val first = profile("p1", "Home", "ab".repeat(16), ForwardConfig("echo", 2222, "tcp", "secret"))
        host.setStateForTest(
            UiState(
                initialized = true,
                engineStarted = true,
                profiles = listOf(first),
            )
        )
        assertEquals("p1", vm.selectedProfileId)
        assertEquals("Home", vm.label)
        assertEquals("ab".repeat(16), vm.hash)
        assertEquals("list-secret", vm.listPassword)
        assertTrue(vm.identify)
        assertEquals("cost", vm.stampMode)
        assertEquals("6", vm.stampCost)
        assertEquals(1, vm.forwards.size)
        assertEquals("secret", vm.forwards.first().password)
    }

    @Test
    fun savedStateRestoresUnsavedFormAndForwards() {
        val handle = SavedStateHandle()
        val vm = ConnectViewModel(host, handle)
        host.setStateForTest(UiState(initialized = true, engineStarted = true))
        vm.setHash("cd".repeat(16))
        vm.setLabel("Draft")
        vm.setStampMode("cost")
        vm.setStampCost("4")
        vm.saveForward(null, ForwardConfig("dns", 5353, "udp", null))

        val restored = ConnectViewModel(host, handle)
        assertEquals("Draft", restored.label)
        assertEquals("cd".repeat(16), restored.hash)
        assertEquals("cost", restored.stampMode)
        assertEquals("4", restored.stampCost)
        assertEquals(1, restored.forwards.size)
        assertEquals("dns", restored.forwards.first().name)
        assertNull(restored.forwards.first().password)
    }

    @Test
    fun newAndDeleteSelectionResetTheForm() {
        val handle = SavedStateHandle()
        val vm = ConnectViewModel(host, handle)
        host.setStateForTest(
            UiState(
                initialized = true,
                engineStarted = true,
                profiles = listOf(
                    profile("p1", "Home", "ab".repeat(16), ForwardConfig("echo", 2222, "tcp", "secret")),
                ),
            )
        )
        vm.newProfile()
        assertNull(vm.selectedProfileId)
        assertEquals("", vm.label)
        assertEquals("", vm.hash)
        assertEquals("", vm.listPassword)
        assertTrue(vm.forwards.isEmpty())
        assertEquals("auto", vm.stampMode)
    }

    @Test
    fun duplicateForwardNamesAreDetectedByList() {
        val handle = SavedStateHandle()
        val vm = ConnectViewModel(host, handle)
        host.setStateForTest(UiState(initialized = true, engineStarted = true))
        vm.setForwards(
            listOf(
                ForwardConfig("web", 8080, "tcp", "a"),
                ForwardConfig("web", 8081, "tcp", "b"),
            )
        )
        val counts = vm.forwards.groupingBy { it.name }.eachCount()
        assertEquals(2, counts["web"])
    }

    @Test
    fun navigationKeepsSettingsAndFollowsActiveSession() {
        assertEquals("session", navigationTarget("connect", active = true))
        assertEquals("connect", navigationTarget("session", active = false))
        assertEquals("settings", navigationTarget("settings", active = true))
        assertEquals("settings", navigationTarget("settings", active = false))
    }

    @Test
    fun sessionViewModelExposesHostState() {
        val sessionVm = SessionViewModel(host)
        host.setStateForTest(
            UiState(initialized = true, engineStarted = true, logEvents = listOf(EngineEvent(type = "link_lost")))
        )
        assertEquals(1, sessionVm.state.value.logEvents.size)
        assertEquals("link_lost", sessionVm.state.value.logEvents.first().type)
    }
}
