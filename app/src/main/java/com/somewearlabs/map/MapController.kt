package com.somewearlabs.map

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.TextView
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.CoordinateBounds
import com.mapbox.maps.MapView
import com.mapbox.maps.viewannotation.geometry
import com.mapbox.maps.viewannotation.viewAnnotationOptions
import com.mapbox.maps.plugin.annotation.annotations
import com.mapbox.maps.plugin.annotation.generated.PolylineAnnotation
import com.mapbox.maps.plugin.annotation.generated.PolylineAnnotationOptions
import com.mapbox.maps.plugin.annotation.generated.createPolylineAnnotationManager
import com.mapbox.maps.plugin.animation.MapAnimationOptions.Companion.mapAnimationOptions
import com.mapbox.maps.plugin.animation.flyTo
import com.mapbox.maps.plugin.locationcomponent.OnIndicatorPositionChangedListener
import com.mapbox.maps.plugin.locationcomponent.location
import com.somewearlabs.xtechhack.R
import com.somewearlabs.xtechhack.ProtoTargetStore
import com.somewearlabs.ataklibs.targets.SelectedTargets
import com.somewearlabs.ataklibs.targets.TargetData
import com.somewearlabs.ataklibs.tracking.TrackingSourceImpl
import com.somewearlabs.ataklibs.util.Scopes
import com.somewear.gen.TargetResponse
import com.somewear.gen.TargetState
import com.somewearlabs.somewearcore.api.logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class MapController(private val mapView: MapView) {

    private data class UserAnnotation(
        val view: View,
        var visualPoint: Point,
        var callsign: String = "",
        var moveAnimator: ValueAnimator? = null,
        var pulseAnimator: AnimatorSet? = null
    )

    private val scope = CoroutineScope(Scopes.main().coroutineContext + SupervisorJob())
    private val annotationManager = mapView.viewAnnotationManager
    private val polylineManager = mapView.annotations.createPolylineAnnotationManager()
    private val userAnnotations = mutableMapOf<String, UserAnnotation>()
    private val userColors = mutableMapOf<String, Int>()

    private data class ProtoAnnotation(
        val view: View,
        var visualPoint: Point,
        var moveAnimator: ValueAnimator? = null
    )

    private val protoAnnotations = mutableMapOf<Long, ProtoAnnotation>()

    private val targetUids = mutableSetOf<String>()
    private val targetAnimators = mutableMapOf<String, ObjectAnimator>()
    private val targetLines = mutableMapOf<String, PolylineAnnotation>()
    private val distanceLabelViews = mutableMapOf<String, View>()

    private var deviceLocation: Point? = null

    private val deviceLocationListener = OnIndicatorPositionChangedListener { point ->
        deviceLocation = point
        updateAllTargetLines()
    }

    private val colorPalette = intArrayOf(
        Color.parseColor("#00BCD4"),
        Color.parseColor("#FFEB3B"),
        Color.parseColor("#4CAF50"),
        Color.parseColor("#FF9800"),
        Color.parseColor("#E91E63"),
        Color.parseColor("#9C27B0"),
        Color.parseColor("#03A9F4"),
        Color.parseColor("#8BC34A"),
        Color.parseColor("#FF5722"),
        Color.parseColor("#00E5FF"),
    )

    init {
        mapView.location.addOnIndicatorPositionChangedListener(deviceLocationListener)

        SelectedTargets.centerOnRequest
            .onEach { uid ->
                val point = userAnnotations[uid]?.visualPoint ?: return@onEach
                centerOn(point)
            }
            .launchIn(scope)
    }

    fun bind(locationUpdates: Flow<TrackingSourceImpl.TrackingLocationUpdate>) {
        locationUpdates
            .onEach { update -> handleLocationUpdate(update) }
            .launchIn(scope)
    }

    fun bindProtoTargets(targets: StateFlow<List<TargetResponse>>) {
        targets
            .onEach { list ->
                val incoming = list.associateBy { it.id }
                protoAnnotations.keys.minus(incoming.keys).forEach { removeProtoAnnotation(it) }
                list.forEach { target ->
                    val loc = target.tracking_location ?: return@forEach
                    val lat = loc.latitude / 1e7
                    val lng = loc.longitude / 1e7
                    if (lat == 0.0 && lng == 0.0) return@forEach
                    val point = Point.fromLngLat(lng, lat)
                    val existing = protoAnnotations[target.id]
                    if (existing != null) {
                        animateProtoTo(target.id, existing, point, target.state)
                    } else {
                        addProtoAnnotation(target, point)
                    }
                }
            }
            .launchIn(scope)
    }

    private fun addProtoAnnotation(target: TargetResponse, point: Point) {
        val view = annotationManager.addViewAnnotation(
            R.layout.proto_target_marker,
            viewAnnotationOptions {
                geometry(point)
                allowOverlap(true)
                allowOverlapWithPuck(true)
            }
        )
        view.findViewById<TextView>(R.id.target_label).text = target.id.toString().takeLast(4)
        view.findViewById<View>(R.id.target_box).background.mutate().setTint(stateColorInt(target.state))
        protoAnnotations[target.id] = ProtoAnnotation(view = view, visualPoint = point)
        logger().debug("MapController: added proto target ${target.id}")
    }

    private fun removeProtoAnnotation(id: Long) {
        protoAnnotations.remove(id)?.let { ann ->
            ann.moveAnimator?.cancel()
            annotationManager.removeViewAnnotation(ann.view)
        }
    }

    private fun animateProtoTo(id: Long, ann: ProtoAnnotation, target: Point, state: TargetState?) {
        ann.view.findViewById<View>(R.id.target_box).background.mutate().setTint(stateColorInt(state))

        if (ann.visualPoint == target) return
        ann.moveAnimator?.cancel()

        val fromLat = ann.visualPoint.latitude()
        val fromLng = ann.visualPoint.longitude()
        ann.moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedFraction
                val pt = Point.fromLngLat(
                    fromLng + (target.longitude() - fromLng) * t,
                    fromLat + (target.latitude() - fromLat) * t
                )
                ann.visualPoint = pt
                annotationManager.updateViewAnnotation(ann.view, viewAnnotationOptions {
                    geometry(pt)
                    allowOverlap(true)
                    allowOverlapWithPuck(true)
                })
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    ann.visualPoint = target
                    ann.moveAnimator = null
                }
            })
            start()
        }
    }

    private fun stateColorInt(state: TargetState?) = when (state) {
        TargetState.TARGET_STATE_ACTIVE      -> Color.parseColor("#226FEE")
        TargetState.TARGET_STATE_ACQUIRED    -> Color.parseColor("#1EB982")
        TargetState.TARGET_STATE_LOST        -> Color.parseColor("#F8C100")
        TargetState.TARGET_STATE_NEUTRALIZED -> Color.parseColor("#E4591D")
        TargetState.TARGET_STATE_INACTIVE    -> Color.parseColor("#9B9B9B")
        else                                 -> Color.parseColor("#5F666C")
    }

    private fun colorForUser(uid: String): Int {
        return userColors.getOrPut(uid) {
            colorPalette[Math.abs(uid.hashCode()) % colorPalette.size]
        }
    }

    private fun handleLocationUpdate(update: TrackingSourceImpl.TrackingLocationUpdate) {
        val user = update.location.user ?: return
        val coordinate = update.location.coordinate ?: return
        val uid = user.uid.ifBlank { user.id }.ifBlank { return }

        val newPoint = Point.fromLngLat(coordinate.longitude, coordinate.latitude)
        val color = colorForUser(uid)

        val existing = userAnnotations[uid]
        if (existing != null) {
            existing.callsign = user.callsign ?: existing.callsign
            existing.view.findViewById<TextView>(R.id.callsign_text).text = user.callsign
            animateTo(uid, existing, newPoint)
        } else {
            val view = annotationManager.addViewAnnotation(
                R.layout.user_map_marker,
                viewAnnotationOptions {
                    geometry(newPoint)
                    allowOverlap(true)
                    allowOverlapWithPuck(true)
                }
            )
            view.findViewById<TextView>(R.id.callsign_text).text = user.callsign
            view.findViewById<View>(R.id.dot).background.mutate().setTint(color)
            val ring = view.findViewById<View>(R.id.pulse_ring)
            ring.background.mutate().setTint(color)
            val pulse = startPulseAnimation(ring)
            view.setOnClickListener { toggleTarget(uid) }
            userAnnotations[uid] = UserAnnotation(
                view = view,
                visualPoint = newPoint,
                callsign = user.callsign ?: "",
                pulseAnimator = pulse
            )
            logger().debug("MapController: added annotation for ${user.callsign}")
        }
    }

    private fun toggleTarget(uid: String) {
        if (uid in targetUids) removeTarget(uid) else addTarget(uid)
    }

    private fun addTarget(uid: String) {
        val ann = userAnnotations[uid] ?: return
        targetUids.add(uid)
        startTargetAnimation(uid)
        updateTargetLine(uid)
        SelectedTargets.addTarget(
            TargetData(
                uid = uid,
                label = ann.callsign,
                lat = ann.visualPoint.latitude(),
                lng = ann.visualPoint.longitude()
            )
        )
    }

    private fun removeTarget(uid: String) {
        targetUids.remove(uid)
        targetAnimators.remove(uid)?.cancel()
        userAnnotations[uid]?.let { ann ->
            ann.view.findViewById<View>(R.id.target_crosshair).visibility = View.GONE
            ann.view.findViewById<View>(R.id.dot).background.setTint(userColors[uid] ?: Color.WHITE)
            ann.view.findViewById<View>(R.id.pulse_ring).visibility = View.VISIBLE
            ann.pulseAnimator?.resume()
        }
        clearTargetLine(uid)
        SelectedTargets.removeTarget(uid)
    }

    private fun startTargetAnimation(uid: String) {
        val ann = userAnnotations[uid] ?: return
        val crosshair = ann.view.findViewById<View>(R.id.target_crosshair)
        val ring = ann.view.findViewById<View>(R.id.pulse_ring)

        ann.pulseAnimator?.pause()
        ring.visibility = View.GONE
        ann.view.findViewById<View>(R.id.dot).background.setTint(Color.RED)

        crosshair.visibility = View.VISIBLE
        targetAnimators[uid] = ObjectAnimator.ofFloat(crosshair, View.ROTATION, 0f, 360f).apply {
            repeatCount = ValueAnimator.INFINITE
            duration = 8000
            interpolator = LinearInterpolator()
            start()
        }
    }

    private fun centerOn(point: Point) {
        mapView.mapboxMap.flyTo(
            CameraOptions.Builder()
                .center(point)
                .zoom(14.0)
                .pitch(mapView.mapboxMap.cameraState.pitch)
                .build(),
            mapAnimationOptions { duration(1000) }
        )
    }

    private fun updateAllTargetLines() {
        targetUids.forEach { uid -> updateTargetLine(uid) }
    }

    private fun updateTargetLine(uid: String) {
        val from = deviceLocation ?: return
        val targetPoint = userAnnotations[uid]?.visualPoint ?: return

        val mid = Point.fromLngLat(
            (from.longitude() + targetPoint.longitude()) / 2,
            (from.latitude() + targetPoint.latitude()) / 2
        )
        val distM = distanceMeters(from, targetPoint)
        val distanceText = formatDistance(distM)
        SelectedTargets.updateTarget(uid, targetPoint.latitude(), targetPoint.longitude(), distM)

        val existingLine = targetLines[uid]
        if (existingLine != null) {
            existingLine.points = listOf(from, targetPoint)
            polylineManager.update(existingLine)
        } else {
            targetLines[uid] = polylineManager.create(
                PolylineAnnotationOptions()
                    .withPoints(listOf(from, targetPoint))
                    .withLineColor("#FFFFFF")
                    .withLineWidth(1.5)
                    .withLineOpacity(0.7)
            )
        }

        val existingLabel = distanceLabelViews[uid]
        if (existingLabel != null) {
            existingLabel.findViewById<TextView>(R.id.distance_text).text = distanceText
            annotationManager.updateViewAnnotation(existingLabel, viewAnnotationOptions {
                geometry(mid)
                allowOverlap(true)
                allowOverlapWithPuck(true)
            })
        } else {
            val labelView = annotationManager.addViewAnnotation(
                R.layout.map_distance_label,
                viewAnnotationOptions {
                    geometry(mid)
                    allowOverlap(true)
                    allowOverlapWithPuck(true)
                }
            )
            labelView.findViewById<TextView>(R.id.distance_text).text = distanceText
            distanceLabelViews[uid] = labelView
        }
    }

    private fun clearTargetLine(uid: String) {
        targetLines.remove(uid)?.let { polylineManager.delete(it) }
        distanceLabelViews.remove(uid)?.let { annotationManager.removeViewAnnotation(it) }
    }

    private fun distanceMeters(a: Point, b: Point): Double {
        val R = 6371000.0
        val dLat = Math.toRadians(b.latitude() - a.latitude())
        val dLon = Math.toRadians(b.longitude() - a.longitude())
        val lat1 = Math.toRadians(a.latitude())
        val lat2 = Math.toRadians(b.latitude())
        val sinLat = Math.sin(dLat / 2)
        val sinLon = Math.sin(dLon / 2)
        val x = sinLat * sinLat + Math.cos(lat1) * Math.cos(lat2) * sinLon * sinLon
        return R * 2 * Math.atan2(Math.sqrt(x), Math.sqrt(1 - x))
    }

    private fun formatDistance(meters: Double) = when {
        meters < 1000 -> "${meters.toInt()} m"
        else -> "${"%.1f".format(meters / 1000)} km"
    }

    private fun animateTo(uid: String, annotation: UserAnnotation, target: Point) {
        annotation.moveAnimator?.cancel()

        val fromLat = annotation.visualPoint.latitude()
        val fromLng = annotation.visualPoint.longitude()
        val toLat = target.latitude()
        val toLng = target.longitude()

        annotation.moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedFraction
                val point = Point.fromLngLat(
                    fromLng + (toLng - fromLng) * t,
                    fromLat + (toLat - fromLat) * t
                )
                annotation.visualPoint = point
                annotationManager.updateViewAnnotation(annotation.view, viewAnnotationOptions {
                    geometry(point)
                    allowOverlap(true)
                    allowOverlapWithPuck(true)
                })
                if (uid in targetUids) updateTargetLine(uid)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    annotation.visualPoint = target
                    annotation.moveAnimator = null
                }
            })
            start()
        }
    }

    private fun startPulseAnimation(ring: View): AnimatorSet {
        val scaleX = ObjectAnimator.ofFloat(ring, View.SCALE_X, 1f, 1.8f).apply {
            repeatCount = ValueAnimator.INFINITE
        }
        val scaleY = ObjectAnimator.ofFloat(ring, View.SCALE_Y, 1f, 1.8f).apply {
            repeatCount = ValueAnimator.INFINITE
        }
        val alpha = ObjectAnimator.ofFloat(ring, View.ALPHA, 0.35f, 0f).apply {
            repeatCount = ValueAnimator.INFINITE
        }
        return AnimatorSet().apply {
            playTogether(scaleX, scaleY, alpha)
            duration = 2000
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    fun getCurrentBounds(): CoordinateBounds {
        val state = mapView.mapboxMap.cameraState
        return mapView.mapboxMap.coordinateBoundsForCamera(
            CameraOptions.Builder()
                .center(state.center)
                .zoom(state.zoom)
                .bearing(state.bearing)
                .pitch(state.pitch)
                .padding(state.padding)
                .build()
        )
    }

    fun getCurrentZoom(): Double = mapView.mapboxMap.cameraState.zoom

    fun destroy() {
        mapView.location.removeOnIndicatorPositionChangedListener(deviceLocationListener)
        targetAnimators.values.forEach { it.cancel() }
        targetUids.toList().forEach { clearTargetLine(it) }
        userAnnotations.values.forEach {
            it.moveAnimator?.cancel()
            it.pulseAnimator?.cancel()
            annotationManager.removeViewAnnotation(it.view)
        }
        userAnnotations.clear()
        protoAnnotations.keys.toList().forEach { removeProtoAnnotation(it) }
        scope.cancel()
    }
}
