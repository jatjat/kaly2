package ca.joelathiessen.kaly2.core.server

import ca.joelathiessen.kaly2.core.server.messages.PastSlamInfosRequest
import ca.joelathiessen.kaly2.core.server.messages.RTMsg
import ca.joelathiessen.kaly2.core.server.messages.RTPose
import ca.joelathiessen.kaly2.core.server.messages.RTSlamInfoMsg
import ca.joelathiessen.kaly2.core.server.messages.RobotSessionSettingsRequest
import ca.joelathiessen.kaly2.core.server.messages.SlamSettingsResponse
import ca.joelathiessen.kaly2.proto.ControlRequest
import ca.joelathiessen.kaly2.proto.GetPastIterationsRequest
import ca.joelathiessen.kaly2.proto.GetPastIterationsResponse
import ca.joelathiessen.kaly2.proto.Iteration
import ca.joelathiessen.kaly2.proto.ModifySessionSettingsRequest
import ca.joelathiessen.kaly2.proto.ModifySessionSettingsResponse
import ca.joelathiessen.kaly2.proto.ModifySlamSettingsRequest
import ca.joelathiessen.kaly2.proto.ModifySlamSettingsResponse
import ca.joelathiessen.kaly2.proto.Particle
import ca.joelathiessen.kaly2.proto.Pose
import ca.joelathiessen.kaly2.proto.SessionServiceGrpc
import ca.joelathiessen.kaly2.proto.SubscribeExistingRequest
import ca.joelathiessen.kaly2.proto.SubscribeNewRequest
import ca.joelathiessen.kaly2.proto.SubscribeResponse
import io.grpc.Status
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver

/** Answers the calls in SessionService.proto. */
class KalySessionService(private val robotSessionManager: RobotSessionManager) : SessionServiceGrpc.SessionServiceImplBase() {

    override fun subscribeNew(request: SubscribeNewRequest, responses: StreamObserver<SubscribeResponse>) {
        Subscriber(responses).subscribe(null)
    }

    override fun subscribeExisting(request: SubscribeExistingRequest, responses: StreamObserver<SubscribeResponse>) {
        Subscriber(responses).subscribe(request.robotSessionId)
    }

    override fun getPastIterations(request: GetPastIterationsRequest, responses: StreamObserver<GetPastIterationsResponse>) {
        val session = findSession(request.robotSessionId, responses) ?: return
        val last = if (request.uptoIterationNo == 0L) Long.MAX_VALUE else request.uptoIterationNo
        val past = session.getPastIterations(PastSlamInfosRequest(session.sid, request.firstIterationNo, last))
        reply(responses, GetPastIterationsResponse.newBuilder().setRobotSessionId(session.sid)
            .addAllIterations(past.slamInfos.map { iteration(it) }).build())
    }

    override fun modifySlamSettings(request: ModifySlamSettingsRequest, responses: StreamObserver<ModifySlamSettingsResponse>) {
        val session = findSession(request.robotSessionId, responses) ?: return
        try {
            applySettings(session, request)
            reply(responses, ModifySlamSettingsResponse.getDefaultInstance())
        } catch (e: IllegalArgumentException) {
            responses.onError(Status.INVALID_ARGUMENT.withDescription(e.message).asRuntimeException())
        }
    }

    override fun modifySessionSettings(request: ModifySessionSettingsRequest, responses: StreamObserver<ModifySessionSettingsResponse>) {
        val session = findSession(request.robotSessionId, responses) ?: return
        applySettings(session, request)
        reply(responses, ModifySessionSettingsResponse.getDefaultInstance())
    }

    override fun control(responses: StreamObserver<SubscribeResponse>): StreamObserver<ControlRequest> {
        val subscriber = Subscriber(responses)
        return object : StreamObserver<ControlRequest> {
            override fun onNext(request: ControlRequest) {
                val session = subscriber.session
                try {
                    when {
                        request.hasSubscribeNew() && session == null -> subscriber.subscribe(null)
                        request.hasModifySlamSettings() && session != null -> applySettings(session, request.modifySlamSettings)
                        request.hasModifySessionSettings() && session != null -> applySettings(session, request.modifySessionSettings)
                        else -> subscriber.fail(Status.FAILED_PRECONDITION, "subscribeNew has to come first, and only once")
                    }
                } catch (e: IllegalArgumentException) {
                    subscriber.fail(Status.INVALID_ARGUMENT, e.message)
                }
            }

            override fun onError(problem: Throwable) = subscriber.unsubscribe()

            override fun onCompleted() {
                subscriber.unsubscribe()
                responses.onCompleted()
            }
        }
    }

    /** Sends one client the steps of one robot, until the client leaves. */
    private inner class Subscriber(responses: StreamObserver<SubscribeResponse>) {
        private val client = responses as ServerCallStreamObserver<SubscribeResponse>
        private val handler = { _: Any, message: RTMsg -> send(message) }
        var session: RobotSession? = null
            private set

        init {
            client.setOnCancelHandler { unsubscribe() }
        }

        fun subscribe(sid: Long?) {
            when (val found = robotSessionManager.getHandler(sid)) {
                is RobotSessionManager.GetHandlerResult.RobotSessionResult -> {
                    session = found.session
                    found.session.subscribeToRTEvents(handler)
                    if (sid == null) {
                        found.session.startRobot()
                    }
                }
                is RobotSessionManager.GetHandlerResult.RemoteRobotSessionAddressResult ->
                    reply(client, SubscribeResponse.newBuilder().setRetryServer(found.address).build())
                else -> fail(Status.NOT_FOUND, "There's no robot session $sid")
            }
        }

        fun unsubscribe() {
            session?.unsubscribeFromRTEvents(handler)
            session = null
        }

        fun fail(status: Status, description: String?) {
            unsubscribe()
            client.onError(status.withDescription(description).asRuntimeException())
        }

        private fun send(message: RTMsg) {
            val step = message.msg
            // Clients that are too slow miss some steps, instead of filling up kaly2's memory
            if (step is RTSlamInfoMsg && client.isReady) {
                client.onNext(SubscribeResponse.newBuilder().setRobotSessionId(step.sessionID).setIteration(iteration(step)).build())
            }
        }
    }

    private fun findSession(sid: Long, responses: StreamObserver<*>): RobotSession? {
        val session = robotSessionManager.findSession(sid)
        if (session == null) {
            responses.onError(Status.NOT_FOUND.withDescription("There's no robot session $sid").asRuntimeException())
        }
        return session
    }

    private fun <T> reply(responses: StreamObserver<T>, response: T) {
        responses.onNext(response)
        responses.onCompleted()
    }

    private fun applySettings(session: RobotSession, settings: ModifySlamSettingsRequest) =
        session.applySlamSettings(SlamSettingsResponse(session.sid, settings.numParticles, settings.sensorDistVar, settings.sensorAngVar))

    private fun applySettings(session: RobotSession, settings: ModifySessionSettingsRequest) {
        session.applyRobotSessionSettings(RobotSessionSettingsRequest(session.sid, settings.shouldRun))
    }

    private fun iteration(step: RTSlamInfoMsg): Iteration {
        val iteration = Iteration.newBuilder().setIterationNo(step.iteration).setTimestamp(step.timestamp)
            .setBestPose(pose(step.bestPose)).setOdoPose(pose(step.odoPose))
            .addAllParticles(step.particles.map { Particle.newBuilder().setX(it.x).setY(it.y).setHeading(it.theta).build() })
        // Real robots don't know their true position
        step.truePose?.let { iteration.setTruePose(pose(it)) }
        return iteration.build()
    }

    private fun pose(pose: RTPose) = Pose.newBuilder().setX(pose.x).setY(pose.y).setHeading(pose.theta).build()
}
