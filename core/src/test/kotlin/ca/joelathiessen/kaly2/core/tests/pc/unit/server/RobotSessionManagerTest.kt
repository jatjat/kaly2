package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.server.RobotSession
import ca.joelathiessen.kaly2.core.server.RobotSessionFactoryResult
import ca.joelathiessen.kaly2.core.server.RobotSessionManager
import ca.joelathiessen.kaly2.core.server.SimRobotSessionFactory
import ca.joelathiessen.kaly2.core.server.messages.RTMsg
import com.nhaarman.mockito_kotlin.any
import com.nhaarman.mockito_kotlin.anyOrNull
import com.nhaarman.mockito_kotlin.mock
import com.nhaarman.mockito_kotlin.verify
import com.nhaarman.mockito_kotlin.whenever
import org.junit.Assert.assertFalse
import org.junit.Test

class RobotSessionManagerTest {
    private val page = { _: Any, _: RTMsg -> }

    private fun makeManager(
        sessions: List<RobotSession>,
        onUnsubscribe: (RobotSessionManager) -> Unit = {}
    ): RobotSessionManager {
        val factory = mock<SimRobotSessionFactory>()
        val manager = RobotSessionManager(null, factory)
        sessions.forEachIndexed { index, session ->
            val sid = index + 1L
            whenever(session.sid).thenReturn(sid)
            whenever(factory.makeRobotSession(anyOrNull(), any())).thenAnswer { making ->
                @Suppress("UNCHECKED_CAST")
                val onNoSubscribers = making.arguments[1] as (Long) -> Unit
                whenever(session.unsubscribeFromRTEvents(anyOrNull())).thenAnswer {
                    onUnsubscribe(manager)
                    onNoSubscribers(sid)
                }
                RobotSessionFactoryResult.LocalRobotSession(session)
            }
            manager.getHandler(null)
        }
        return manager
    }

    @Test
    fun closingAPageUnsubscribesItFromEverySession() {
        val sessions = List(3) { mock<RobotSession>() }
        val manager = makeManager(sessions)

        manager.unsubscribeHandlerFromAllRTEvents(page)

        sessions.forEach { verify(it).unsubscribeFromRTEvents(page) }
    }

    @Test
    fun closingAPageDoesNotHoldTheManagersLockWhileUnsubscribing() {
        val session = mock<RobotSession>()
        var held = false
        val manager = makeManager(listOf(session), { held = Thread.holdsLock(it) })

        manager.unsubscribeHandlerFromAllRTEvents(page)

        verify(session).unsubscribeFromRTEvents(page)
        assertFalse(held)
    }
}
