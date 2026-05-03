package com.somewearlabs.xtechhack

import com.somewear.gen.TargetResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ProtoTargetStore {
    private val _targets = MutableStateFlow<List<TargetResponse>>(emptyList())
    val targets: StateFlow<List<TargetResponse>> = _targets.asStateFlow()

    fun upsert(target: TargetResponse) {
        val current = _targets.value.toMutableList()
        val idx = current.indexOfFirst { it.id == target.id }
        if (idx >= 0) current[idx] = target else current.add(target)
        _targets.value = current
    }
}
