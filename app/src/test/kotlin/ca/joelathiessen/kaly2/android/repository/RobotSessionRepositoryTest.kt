package ca.joelathiessen.kaly2.android.repository

import ca.joelathiessen.kaly2.core.server.messages.PastSlamInfosResponse
import ca.joelathiessen.kaly2.core.server.messages.RTPose
import ca.joelathiessen.kaly2.core.server.messages.RTRobotMsg
import ca.joelathiessen.kaly2.core.server.messages.RTSlamInfoMsg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

fun step(number: Long, sid: Long = 7) =
    RTSlamInfoMsg(sid, number, 0, emptyList(), emptyList(), RTPose(number.toFloat(), 0f, 0f), RTPose(0f, 0f, 0f), null)

/** Pretends to be the server, so the test decides when and what it answers. */
class FakeApiService : RobotSessionApiService {
    var send: (RTRobotMsg) -> Unit = {}
    var failWith: ApiServiceFailure? = null
    var failToRun: ApiServiceFailure? = null
    var past = listOf<RTSlamInfoMsg>()
    val asked = ArrayList<String>()

    private fun answer(what: String, onFailure: (ApiServiceFailure) -> Unit, onSuccess: () -> Unit) {
        asked.add(what)
        failWith?.let(onFailure) ?: onSuccess()
    }

    override fun subscribeToRobotSession(sessionID: Long?, isReal: Boolean, subscriber: (RTRobotMsg) -> Unit,
                                         onResponse: (sessionID: Long) -> Unit, onFailure: (error: ApiServiceFailure) -> Unit) =
        answer("subscribe $sessionID $isReal", onFailure) {
            send = subscriber
            onResponse(sessionID ?: 7)
        }

    override fun unsubscribeFromRobotSession(onResponse: () -> Unit, onFailure: (failure: ApiServiceFailure) -> Unit) =
        answer("unsubscribe", onFailure, onResponse)

    override fun getPastIterations(firstItr: Long, lastItr: Long, onResponse: (pastIterations: PastSlamInfosResponse) -> Unit,
                                   onFailure: (failure: ApiServiceFailure) -> Unit) =
        answer("past from $firstItr", onFailure) { onResponse(PastSlamInfosResponse(past.filter { it.iteration >= firstItr })) }

    override fun setRobotSessionSettings(shouldRun: Boolean, onResponse: () -> Unit, onFailure: (failure: ApiServiceFailure) -> Unit) =
        answer("run $shouldRun", onFailure) { failToRun?.let(onFailure) ?: onResponse() }

    override fun setSlamSettings(numParticles: Int, sensorAngVar: Float, sensorDistVar: Float, onResponse: () -> Unit,
                                 onFailure: (failure: ApiServiceFailure) -> Unit) =
        answer("slam $numParticles $sensorAngVar $sensorDistVar", onFailure, onResponse)
}

class RobotSessionRepositoryTest {
    private val api = FakeApiService()
    private val repository = RobotSessionRepository(api)
    private val received = ArrayList<RTRobotMsg>()
    private val happened = ArrayList<Any?>()

    private fun subscribe(sid: Long? = null) =
        repository.subscribeToRobotSession(sid, true, { received.add(it) }, { happened.add(it) }, { happened.add(it.javaClass.simpleName) })

    private fun pastNumbers(): List<Long>? {
        var numbers: List<Long>? = null
        repository.getPastIterations({ past -> numbers = past?.map { it.iteration } }, { happened.add(it.javaClass.simpleName) })
        return numbers
    }

    @Test
    fun passesOnStepsFromTheRobotItSubscribedTo() {
        subscribe()
        api.send(step(0))

        assertEquals(listOf("subscribe null true"), api.asked)
        assertEquals(listOf<Any?>(7L), happened)
        assertEquals(1, received.size)
    }

    @Test
    fun onlySubscribesOnce() {
        subscribe()
        subscribe()

        assertEquals(listOf("RepositoryAlreadySubscribedFailure"), happened.drop(1))
        assertEquals(1, api.asked.size)
    }

    @Test
    fun saysWhenSubscribingFailsAndCanTryAgain() {
        api.failWith = NoSessionObtainedFailure()
        subscribe()
        api.failWith = null
        subscribe()

        assertEquals(listOf("RepositoryApiServiceFailure", 7L), happened)
    }

    @Test
    fun canSubscribeToAnotherRobotAfterUnsubscribing() {
        subscribe()
        repository.unsubscribeFromRobotSession({ happened.add("unsubscribed") }, { happened.add(it) })
        subscribe(8)

        assertEquals(listOf(7L, "unsubscribed", 8L), happened)
    }

    @Test
    fun canTryToUnsubscribeAgain() {
        subscribe()
        api.failWith = ApiServiceFailure()
        repository.unsubscribeFromRobotSession({}, { happened.add(it.javaClass.simpleName) })
        api.failWith = null
        repository.unsubscribeFromRobotSession({ happened.add("unsubscribed") }, {})
        subscribe(8)

        assertEquals(listOf(7L, "RepositoryApiServiceFailure", "unsubscribed", 8L), happened)
    }

    @Test
    fun refusesToSubscribeWhileUnsubscribing() {
        val slowApi = object : RobotSessionApiService by api {
            override fun unsubscribeFromRobotSession(onResponse: () -> Unit, onFailure: (failure: ApiServiceFailure) -> Unit) {}
        }
        val slow = RobotSessionRepository(slowApi)
        slow.unsubscribeFromRobotSession({}, {})
        slow.subscribeToRobotSession(null, true, {}, {}, { happened.add(it.javaClass.simpleName) })

        assertEquals(listOf<Any?>("RepositoryIsUnsubscribingFailure"), happened)
    }

    @Test
    fun onlyFetchesStepsWhenItIsMissingSome() {
        subscribe()
        api.send(step(1))
        assertEquals(listOf(1L), pastNumbers())
        (2L..4L).forEach { api.send(step(it)) }

        assertEquals(listOf(1L, 2L, 3L, 4L), pastNumbers())
        assertEquals(listOf("subscribe null true", "past from 0"), api.asked)
    }

    @Test
    fun fetchesTheStepsItMissedInOrderAndWithoutRepeats() {
        subscribe()
        listOf(1L, 2L).forEach { api.send(step(it)) }
        pastNumbers()
        listOf(5L, 6L).forEach { api.send(step(it)) }
        api.past = (1L..7L).map { step(it) }

        assertEquals((1L..7L).toList(), pastNumbers())
        assertEquals("past from 3", api.asked.last())
        assertEquals("and remembers them", (1L..7L).toList(), pastNumbers())
        assertEquals(3, api.asked.size)
    }

    @Test
    fun fetchesTheStepsFromBeforeItSubscribed() {
        subscribe(8)
        api.past = (1L..5L).map { step(it, 8) }
        api.send(step(5, 8))

        assertEquals((1L..5L).toList(), pastNumbers())
    }

    @Test
    fun saysWhenPastStepsCannotBeFetched() {
        assertEquals(null, pastNumbers())
        assertEquals("there's no robot yet", listOf<Any?>("NoSessionPresentFailure"), happened)

        subscribe()
        api.failWith = ApiServiceFailure()
        pastNumbers()
        assertEquals("ApiServiceFailure", happened.last())
    }

    @Test
    fun passesOnSettingsAndTheirFailures() {
        repository.setRobotSessionSettings(false, { happened.add("ran") }, {})
        repository.setSlamSettings(5, 0.1f, 0.2f, { happened.add("set") }, {})
        api.failWith = NoSessionPresentFailure()
        repository.setRobotSessionSettings(true, {}, { happened.add(it) })
        repository.setSlamSettings(5, 0.1f, 0.2f, {}, { happened.add(it) })

        assertEquals(listOf("run false", "slam 5 0.1 0.2", "run true", "slam 5 0.1 0.2"), api.asked)
        assertEquals(listOf("ran", "set"), happened.take(2))
        assertTrue(happened.drop(2).all { (it as RepositoryApiServiceFailure).apiServiceError is NoSessionPresentFailure })
    }

    @Test
    fun ignoresMessagesThatAreNotSteps() {
        subscribe()
        api.send(object : RTRobotMsg { override val MSG_TYPE = "other" })

        assertEquals(1, received.size)
        assertEquals(emptyList<Long>(), pastNumbers())
    }
}
