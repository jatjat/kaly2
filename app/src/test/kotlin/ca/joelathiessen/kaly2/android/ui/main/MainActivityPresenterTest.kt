package ca.joelathiessen.kaly2.android.ui.main

import androidx.test.core.app.ApplicationProvider
import ca.joelathiessen.kaly2.android.AndroidApp
import ca.joelathiessen.kaly2.android.AppConfig
import ca.joelathiessen.kaly2.android.repository.FakeApiService
import ca.joelathiessen.kaly2.android.repository.NoSessionObtainedFailure
import ca.joelathiessen.kaly2.android.repository.NoSessionPresentFailure
import ca.joelathiessen.kaly2.android.repository.RobotSessionRepository
import ca.joelathiessen.kaly2.android.repository.step
import ca.joelathiessen.kaly2.core.server.messages.RTRobotMsg
import ca.joelathiessen.kaly2.core.server.messages.RTSlamInfoMsg
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class MainActivityPresenterTest {
    private class FakeView : MainActivityView {
        val shown = ArrayList<List<Long>?>()
        val bonded = ArrayList<String>()
        var searches = 0

        override fun showIterations(itrs: List<RTSlamInfoMsg>?) {
            shown.add(itrs?.map { it.iteration })
        }

        override fun createBTBond(address: String, pin: String) {
            bonded.add("$address $pin")
        }

        override fun findBluetoothDevices() {
            searches++
        }
    }

    private val api = FakeApiService()
    private val view = FakeView()
    private fun presenter() = MainActivityPresenter(RobotSessionRepository(api), AppConfig(ApplicationProvider.getApplicationContext<AndroidApp>()))

    @Test
    fun startsTheRealRobotRightAway() {
        presenter()

        assertEquals(listOf("subscribe null true", "run true"), api.asked)
    }

    @Test
    fun showsStepsOnlyWhileTheScreenIsThere() {
        val presenter = presenter()
        api.send(step(0))
        presenter.onViewAttached(view)
        api.send(step(1))
        presenter.onViewDetached()
        api.send(step(2))
        presenter.onViewAttached(view)

        assertEquals(listOf(listOf(0L), listOf(0L, 1L), listOf(0L, 1L, 2L)), view.shown)
    }

    @Test
    fun copesWithNoRobotAndOtherMessages() {
        api.failWith = NoSessionObtainedFailure()
        presenter().onViewAttached(view)
        assertEquals(listOf("subscribe null true"), api.asked)

        api.failWith = null
        presenter().onViewAttached(view)
        val before = view.shown.size
        api.send(object : RTRobotMsg { override val MSG_TYPE = "other" })
        assertEquals(before, view.shown.size)
    }

    @Test
    fun stillShowsStepsWhenTheRobotWasNotStarted() {
        api.failToRun = NoSessionPresentFailure()
        val presenter = presenter()
        presenter.onViewAttached(view)
        api.send(step(1))

        assertEquals(listOf(emptyList(), listOf(1L)), view.shown)
    }

    @Test
    fun pairsWithTheRobotAndItsSensor() {
        val presenter = presenter()
        presenter.onBluetoothDeviceFound("no screen yet", "EV3")
        presenter.onViewAttached(view)

        presenter.onBluetoothDeviceFound("a", "EV3")
        presenter.onBluetoothDeviceFound("b", "HC05")
        presenter.onBluetoothDeviceFound("c", "Headphones")

        assertEquals(listOf("a 1234", "b 1234"), view.bonded)
    }

    @Test
    fun searchesAgainUntilTheRobotAndItsSensorArePaired() {
        val presenter = presenter()
        presenter.onViewAttached(view)

        presenter.onBluetoothDevicePaired(listOf("Headphones", null, "EV3"))
        assertEquals(1, view.searches)
        presenter.onBluetoothDevicePaired(listOf("Headphones", null, "EV3", "HC05"))
        assertEquals(1, view.searches)
    }
}
