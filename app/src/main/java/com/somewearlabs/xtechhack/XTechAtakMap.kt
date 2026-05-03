package com.somewearlabs.xtechhack

import android.Manifest
import android.content.Context
import android.graphics.Color
import android.widget.RelativeLayout
import androidx.annotation.RequiresPermission
import androidx.core.content.edit
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.ImageHolder
import com.mapbox.maps.MapView
import com.mapbox.maps.Style
import com.mapbox.maps.extension.style.expressions.dsl.generated.interpolate
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.rasterDemSource
import com.mapbox.maps.extension.style.terrain.generated.setTerrain
import com.mapbox.maps.extension.style.terrain.generated.terrain
import com.mapbox.maps.plugin.LocationPuck2D
import com.mapbox.maps.plugin.animation.MapAnimationOptions.Companion.mapAnimationOptions
import com.mapbox.maps.plugin.animation.flyTo
import com.mapbox.maps.plugin.locationcomponent.location
import com.somewearlabs.ataklibs.R as AtakLibsR
import com.somewearlabs.ataklibs.model.TrackingLocation
import com.somewearlabs.ataklibs.view.AtakMapItem
import com.somewearlabs.ataklibs.view.SomewearMap
import com.somewearlabs.map.LocationManager
import com.somewearlabs.map.toTrackingCoordinate
import com.somewearlabs.somewearshared.core.api.TrackingCoordinate
import kotlinx.coroutines.flow.StateFlow

enum class MapStyleOption(val label: String) {
    DARK_3D("Satellite"),
    SATELLITE_3D("Dark 3D")
}

private const val PREFS_NAME = "map_prefs"
private const val KEY_STYLE = "map_style"
private const val KEY_PITCH = "map_pitch"
private const val KEY_BEARING = "map_bearing"

class XTechAtakMap(override val parentLayout: RelativeLayout) : SomewearMap {

    private val prefs = parentLayout.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var mapView: MapView
    private var locationManager: LocationManager? = null
    val locationUpdates: StateFlow<android.location.Location?>? get() = locationManager?.locationUpdates
    private var currentStyle: MapStyleOption
    private var isInitialLoad = true

    init {
        currentStyle = prefs.getString(KEY_STYLE, null)
            ?.let { runCatching { MapStyleOption.valueOf(it) }.getOrNull() }
            ?: MapStyleOption.DARK_3D

        mapView = parentLayout.findViewById(R.id.mapView)
        mapView.mapboxMap.addOnMapIdleListener { saveCamera() }
        when (currentStyle) {
            MapStyleOption.DARK_3D -> loadMap()
            MapStyleOption.SATELLITE_3D -> loadSatelliteStyle()
        }
    }

    fun cycleStyle() {
        currentStyle = when (currentStyle) {
            MapStyleOption.DARK_3D -> MapStyleOption.SATELLITE_3D
            MapStyleOption.SATELLITE_3D -> MapStyleOption.DARK_3D
        }
        prefs.edit { putString(KEY_STYLE, currentStyle.name) }
        when (currentStyle) {
            MapStyleOption.DARK_3D -> loadMap()
            MapStyleOption.SATELLITE_3D -> loadSatelliteStyle()
        }
    }

    fun centerOnMyLocation(rightInsetPx: Double = 0.0) {
        val location = locationManager?.currentLocation ?: return
        val point = Point.fromLngLat(location.longitude, location.latitude)
        mapView.mapboxMap.flyTo(
            CameraOptions.Builder()
                .center(point)
                .zoom(16.0)
                .pitch(mapView.mapboxMap.cameraState.pitch)
                .padding(EdgeInsets(0.0, 0.0, 0.0, rightInsetPx))
                .build(),
            mapAnimationOptions { duration(800) }
        )
    }

    fun centerOn(lat: Double, lng: Double, rightInsetPx: Double = 0.0) {
        val state = mapView.mapboxMap.cameraState
        mapView.mapboxMap.flyTo(
            CameraOptions.Builder()
                .center(Point.fromLngLat(lng, lat))
                .zoom(state.zoom)
                .bearing(state.bearing)
                .pitch(state.pitch)
                .padding(EdgeInsets(0.0, 0.0, 0.0, rightInsetPx))
                .build(),
            mapAnimationOptions { duration(800) }
        )
    }

    fun getCurrentStyleUri(): String = when (currentStyle) {
        MapStyleOption.DARK_3D -> Style.DARK
        MapStyleOption.SATELLITE_3D -> Style.SATELLITE_STREETS
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    fun onStart() {
        locationManager = LocationManager(parentLayout.context, mapView.mapboxMap)
        locationManager?.startLocationTracking()
    }

    private fun loadMap() {
        mapView.mapboxMap.loadStyle(FileTools.getStyle(mapView.context)) { onStyleLoaded() }
    }

    private fun loadSatelliteStyle() {
        mapView.mapboxMap.loadStyle(Style.SATELLITE_STREETS) { style ->
            style.addSource(rasterDemSource("terrain-dem") {
                url("mapbox://mapbox.mapbox-terrain-dem-v1")
                tileSize(512L)
                maxzoom(14L)
            })
            style.setTerrain(terrain("terrain-dem") { exaggeration(1.5) })
            onStyleLoaded()
        }
    }

    private fun onStyleLoaded() {
        if (isInitialLoad) {
            restoreCamera()
            isInitialLoad = false
        }
        initLocationComponent()
    }

    private fun restoreCamera() {
        val pitch = prefs.getFloat(KEY_PITCH, 0f).toDouble()
        val bearing = prefs.getFloat(KEY_BEARING, 0f).toDouble()
        if (pitch != 0.0 || bearing != 0.0) {
            mapView.mapboxMap.setCamera(
                CameraOptions.Builder().pitch(pitch).bearing(bearing).build()
            )
        }
    }

    private fun saveCamera() {
        val camera = mapView.mapboxMap.cameraState
        prefs.edit {
            putFloat(KEY_PITCH, camera.pitch.toFloat())
            putFloat(KEY_BEARING, camera.bearing.toFloat())
        }
    }

    private fun initLocationComponent() {
        val blue = Color.parseColor("#226FEE")
        mapView.location.enabled = true
        mapView.location.pulsingEnabled = true
        mapView.location.pulsingColor = blue
        mapView.location.locationPuck = LocationPuck2D(
            topImage = ImageHolder.from(R.drawable.my_location_dot),
            scaleExpression = interpolate {
                linear()
                zoom()
                stop { literal(0.0); literal(0.5) }
                stop { literal(20.0); literal(0.8) }
            }.toJson()
        )
    }

    override val isPortrait: Boolean get() = true
    override var useDebugStaleThreshold: Boolean = false

    override fun jumpToUser(uid: String?, trackingLocation: TrackingLocation?) {}

    override fun currentCoordinate(): TrackingCoordinate? {
        return locationManager?.currentLocation?.toTrackingCoordinate()
    }

    override fun jumpToMapItem(uid: String) {}

    override fun mapItemForUid(uid: String): AtakMapItem? = null
}
