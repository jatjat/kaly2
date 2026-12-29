package ca.joelathiessen.kaly2.android.repository

import ca.joelathiessen.kaly2.core.server.messages.PastSlamInfosResponse
import ca.joelathiessen.kaly2.core.server.messages.RTRobotMsg
import ca.joelathiessen.kaly2.core.server.messages.RTSlamInfoMsg
import java.util.TreeMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RobotSessionRepository @Inject constructor(private val apiService: RobotSessionApiService) {
    private var currentSessionID: Long? = null // start unsubscribed
    private val iterationsCache = HashMap<Long, TreeMap<Long, RTSlamInfoMsg>>()
    private val completeUpTo = HashMap<Long, Long>()
    private var unsubscribing = false

    fun subscribeToRobotSession(sessionID: Long?, isReal: Boolean, subscriber: (RTRobotMsg) -> Unit,
                                onResponse: (sessionID: Long?) -> Unit, onFailure: (failure: RepositoryFailure) -> Unit) {
        if (unsubscribing == true) {
            onFailure(RepositoryIsUnsubscribingFailure())
        } else if (currentSessionID != null) {
            onFailure(RepositoryAlreadySubscribedFailure())
        } else {
            apiService.subscribeToRobotSession(sessionID, isReal, { rtRobotMsg: RTRobotMsg ->
                updateCaches(rtRobotMsg)
                subscriber(rtRobotMsg)
            }, { apiSessionID: Long? ->
                currentSessionID = apiSessionID
                onResponse(apiSessionID)
            }, { apiFailure: ApiServiceFailure ->
                onFailure(RepositoryApiServiceFailure(apiFailure))
            })
        }
    }

    private fun updateCaches(info: RTRobotMsg) {
        when (info) {
            is RTSlamInfoMsg -> {
                val sesID = info.sessionID
                iterationsCache.getOrPut(sesID) { TreeMap() }[info.iteration] = info
                completeUpTo[sesID]?.let { findFirstGap(sesID, it) }
            }
        }
    }

    private fun findFirstGap(sesID: Long, from: Long) {
        var last = from
        while (iterationsCache.getValue(sesID).containsKey(last + 1)) last++
        completeUpTo[sesID] = last
    }

    fun unsubscribeFromRobotSession(onResponse: () -> Unit, onFailure: (failure: RepositoryFailure) -> Unit) {
        unsubscribing = true
        apiService.unsubscribeFromRobotSession({
            unsubscribing = false
            currentSessionID = null
            onResponse()
        }, { apiFailure: ApiServiceFailure ->
            onFailure(RepositoryApiServiceFailure(apiFailure))
        })
    }

    fun getPastIterations(onResponse: (pastIterations: List<RTSlamInfoMsg>?) -> Unit, onFailure: (failure: ApiServiceFailure) -> Unit) {
        val locSes = currentSessionID
        if (locSes == null) {
            onFailure(NoSessionPresentFailure())
            return
        }
        val cachedItrs = iterationsCache.getOrPut(locSes) { TreeMap() }
        val lastBeforeGap = completeUpTo[locSes]
        if (lastBeforeGap != null && lastBeforeGap == cachedItrs.lastKey()) {
            onResponse(cachedItrs.values.toList())
        } else {
            val firstDesiredItr = if (lastBeforeGap != null) lastBeforeGap + 1 else 0
            apiService.getPastIterations(firstDesiredItr, Int.MAX_VALUE.toLong(), { past: PastSlamInfosResponse ->
                past.slamInfos.forEach { cachedItrs[it.iteration] = it }
                if (cachedItrs.isNotEmpty()) findFirstGap(locSes, lastBeforeGap ?: cachedItrs.firstKey())
                onResponse(cachedItrs.values.toList())
            }, onFailure)
        }
    }

    fun setRobotSessionSettings(shouldRun: Boolean, onResponse: () -> Unit, onFailure: (failure: RepositoryFailure) -> Unit) {
        apiService.setRobotSessionSettings(shouldRun, {
            onResponse()
        }, { apiFailure ->
            onFailure(RepositoryApiServiceFailure(apiFailure))
        })
    }

    fun setSlamSettings(numParticles: Int, sensorAngVar: Float, sensorDistVar: Float, onResponse: () -> Unit,
                        onFailure: (failure: RepositoryApiServiceFailure) -> Unit) {
        apiService.setSlamSettings(numParticles, sensorAngVar, sensorDistVar, {
            onResponse()
        }, { apiFailure ->
            onFailure(RepositoryApiServiceFailure(apiFailure))
        })
    }
}

