package com.somewearlabs.map

import android.Manifest
import android.content.Context
import android.location.Location
import android.os.Looper
import androidx.annotation.RequiresPermission
import com.google.android.gms.location.*
import com.mapbox.maps.MapboxMap
import com.somewearlabs.ataklibs.util.TakLiveLocationUtil
import com.somewearlabs.somewearcore.api.logger
import com.somewearlabs.somewearshared.core.api.TrackingCoordinate
import com.somewearlabs.somewearshared.core.common.Coordinate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.Instant

class LocationManager(
    private val context: Context,
    private val mapboxMap: MapboxMap,
    private val takLiveLocationUtil: TakLiveLocationUtil = TakLiveLocationUtil.instance
) {
    private val _locationUpdates = MutableStateFlow<Location?>(null)
    val locationUpdates: StateFlow<Location?> = _locationUpdates.asStateFlow()

    val currentLocation: Location? get() = _locationUpdates.value

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var fusedLocationClient: FusedLocationProviderClient? =
        LocationServices.getFusedLocationProviderClient(context)
    private var locationCallback: LocationCallback? = null
    private var isTrackingLocation = false

    @RequiresPermission(anyOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    fun startLocationTracking(
        intervalMillis: Long = DEFAULT_INTERVAL,
        priority: Int = Priority.PRIORITY_HIGH_ACCURACY
    ) {
        if (isTrackingLocation) stopLocationTracking()

        val request = LocationRequest.Builder(priority, intervalMillis)
            .setMinUpdateIntervalMillis(intervalMillis / 2)
            .setWaitForAccurateLocation(false)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { handleLocationUpdate(it) }
            }
        }

        fusedLocationClient?.requestLocationUpdates(request, locationCallback!!, Looper.getMainLooper())
        isTrackingLocation = true
        logger().debug("Location tracking started, interval=${intervalMillis}ms")
    }

    fun stopLocationTracking() {
        locationCallback?.let { fusedLocationClient?.removeLocationUpdates(it) }
        locationCallback = null
        isTrackingLocation = false
    }

    fun destroy() {
        stopLocationTracking()
        scope.cancel()
        fusedLocationClient = null
    }

    private fun handleLocationUpdate(location: Location) {
        _locationUpdates.value = location
        takLiveLocationUtil.updateCurrentLocation(location.toTrackingCoordinate())
        logger().debug("Location updated: accuracy=${location.accuracy}")
    }

    companion object {
        private const val DEFAULT_INTERVAL = 5000L
    }
}

fun Location.toTrackingCoordinate(): TrackingCoordinate = TrackingCoordinate(
    coordinate = Coordinate.build(latitude, longitude)!!,
    timestamp = Instant.fromEpochMilliseconds(time),
    altitude = altitude.toFloat(),
    speedOverGround = speed,
    courseOverGround = bearing
)
