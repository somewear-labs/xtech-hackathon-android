package com.somewearlabs.ataklibs.targets

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object SelectedTargets {
    private val _selectedTargets = MutableStateFlow<List<TargetData>>(emptyList())
    val selectedTargets: StateFlow<List<TargetData>> = _selectedTargets.asStateFlow()

    // Emits the uid of the target to center the map on
    private val _centerOnRequest = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val centerOnRequest: SharedFlow<String> = _centerOnRequest.asSharedFlow()

    fun addTarget(target: TargetData) {
        if (_selectedTargets.value.none { it.uid == target.uid }) {
            _selectedTargets.value = _selectedTargets.value + target
        }
    }

    fun removeTarget(uid: String) {
        _selectedTargets.value = _selectedTargets.value.filter { it.uid != uid }
    }

    fun updateTarget(uid: String, lat: Double, lng: Double, distance: Double?) {
        _selectedTargets.value = _selectedTargets.value.map {
            if (it.uid == uid) it.copy(lat = lat, lng = lng, distance = distance) else it
        }
    }

    fun requestCenterOn(uid: String) {
        _centerOnRequest.tryEmit(uid)
    }
}
