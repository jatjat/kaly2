package ca.joelathiessen.kaly2.core.tests.pc.unit.server

import ca.joelathiessen.kaly2.core.server.KalyWebSocket
import ca.joelathiessen.kaly2.core.server.RobotSession
import ca.joelathiessen.kaly2.core.server.RobotSessionManager
import com.google.gson.JsonParser
import com.nhaarman.mockito_kotlin.any
import com.nhaarman.mockito_kotlin.argumentCaptor
import com.nhaarman.mockito_kotlin.mock
import com.nhaarman.mockito_kotlin.verify
import com.nhaarman.mockito_kotlin.whenever
import org.eclipse.jetty.websocket.WebSocket
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.atLeastOnce

class KalyWebSocketTest {

    @Test
    fun resetGivesThePageANewRobot() {
        val oldRobot = mock<RobotSession>()
        whenever(oldRobot.sid).thenReturn(1L)
        val newRobot = mock<RobotSession>()
        whenever(newRobot.sid).thenReturn(2L)
        whenever(newRobot.applyRobotSessionSettings(any())).thenReturn(true)
        val manager = mock<RobotSessionManager>()
        whenever(manager.getHandler(1L)).thenReturn(RobotSessionManager.GetHandlerResult.RobotSessionResult(oldRobot))
        whenever(manager.getHandler(null)).thenReturn(RobotSessionManager.GetHandlerResult.RobotSessionResult(newRobot))
        val connection = mock<WebSocket.Connection>()
        val socket = KalyWebSocket(manager)
        socket.onOpen(connection)
        socket.onMessage("""{"msgType":"robotSessionSubscribe","msg":{"sessionID":1}}""")

        socket.onMessage("""{"msgType":"robotSessionSettings","msg":{"sessionID":1,"shouldRun":true,"shouldReset":true}}""")

        verify(oldRobot).unsubscribeFromRTEvents(any())
        verify(newRobot).subscribeToRTEvents(any())
        verify(newRobot).applyRobotSessionSettings(any())
        val sent = argumentCaptor<String>()
        verify(connection, atLeastOnce()).sendMessage(sent.capture())
        val reply = JsonParser().parse(sent.lastValue).asJsonObject["msg"].asJsonObject
        assertEquals(2L, reply["sessionID"].asLong)
        assertEquals(true, reply["isRunning"].asBoolean)
    }
}
