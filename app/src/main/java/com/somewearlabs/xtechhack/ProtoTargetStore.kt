package com.somewearlabs.xtechhack

import android.util.Log
import com.mapbox.geojson.Point
import com.somewear.gen.TargetResponse
import com.somewear.gen.TargetState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// State machine: UNKNOWN → CONFIRMED | INACTIVE; CONFIRMED → NEUTRALIZED; terminals: INACTIVE, NEUTRALIZED
private val STATE_TRANSITIONS: Map<TargetState, Set<TargetState>> = mapOf(
    TargetState.TARGET_STATE_UNKNOWN     to setOf(TargetState.TARGET_STATE_CONFIRMED, TargetState.TARGET_STATE_INACTIVE),
    TargetState.TARGET_STATE_CONFIRMED   to setOf(TargetState.TARGET_STATE_NEUTRALIZED),
    TargetState.TARGET_STATE_NEUTRALIZED to emptySet(),
    TargetState.TARGET_STATE_INACTIVE    to emptySet(),
)

private fun isValidTransition(from: TargetState?, to: TargetState): Boolean {
    if (from == null || from == to) return true
    return STATE_TRANSITIONS[from]?.contains(to) == true
}

object ProtoTargetStore {
    private val _targets = MutableStateFlow<List<TargetResponse>>(emptyList())
    val targets: StateFlow<List<TargetResponse>> = _targets.asStateFlow()

    val centerOnRequest = MutableSharedFlow<Point>(extraBufferCapacity = 1)
    val stateUpdateRequest = MutableSharedFlow<Pair<Int, TargetState>>(extraBufferCapacity = 8)

    var activeConversationId: String? = null

    fun upsert(target: TargetResponse) {
        val current = _targets.value.toMutableList()
        val idx = current.indexOfFirst { it.id == target.id }
        Log.d("ProtoTargetStore", "upsert: incoming id=${target.id} state=${target.state} existingIds=${current.map { it.id }} match=${idx >= 0}")
        if (idx >= 0) {
            val existing = current[idx]
            if (!isValidTransition(existing.state, target.state)) {
                Log.d("ProtoTargetStore", "upsert: BLOCKED id=${target.id} transition=${existing.state}→${target.state}")
                return
            }
            val loc = target.tracking_location
            val isZeroLocation = loc == null || (loc.latitude == 0 && loc.longitude == 0)
            current[idx] = TargetResponse(
                id = target.id,
                updated_date = target.updated_date,
                tracking_location = if (isZeroLocation) existing.tracking_location else loc,
                state = target.state,
                workspace_id = target.workspace_id,
            )
        } else {
            current.add(target)
        }
        _targets.value = current.sortedByDescending {
            val ts = it.updated_date
            if (ts != null) ts.seconds * 1_000_000_000L + ts.nanos else Long.MIN_VALUE
        }
    }

    fun updateState(targetId: Int, newState: TargetState) {
        val current = _targets.value.toMutableList()
        val idx = current.indexOfFirst { it.id == targetId }
        if (idx < 0) return
        val old = current[idx]
        if (!isValidTransition(old.state, newState)) return
        current[idx] = TargetResponse(
            id = old.id,
            updated_date = old.updated_date,
            tracking_location = old.tracking_location,
            state = newState,
            workspace_id = old.workspace_id,
        )
        _targets.value = current
        stateUpdateRequest.tryEmit(Pair(targetId, newState))
    }
}
