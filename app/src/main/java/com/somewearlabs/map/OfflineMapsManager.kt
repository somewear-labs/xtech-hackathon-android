package com.somewearlabs.map

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.mapbox.common.Cancelable
import com.mapbox.common.NetworkRestriction
import com.mapbox.common.TileRegionLoadOptions
import com.mapbox.common.TileRegionLoadProgress
import com.mapbox.common.TileStore
import com.mapbox.geojson.Point
import com.mapbox.geojson.Polygon
import com.mapbox.maps.CoordinateBounds
import com.mapbox.maps.OfflineManager
import com.mapbox.maps.TilesetDescriptorOptions

data class OfflineRegionInfo(
    val id: String,
    val name: String,
    val completedCount: Long,
    val requiredCount: Long
) {
    val isComplete get() = requiredCount > 0 && completedCount >= requiredCount
    val progressFraction get() = if (requiredCount > 0) completedCount.toFloat() / requiredCount.toFloat() else 0f
}

class OfflineMapsManager(context: Context) {

    private val tileStore = TileStore.create()
    private val offlineManager = OfflineManager()
    private val prefs = context.getSharedPreferences("offline_map_names", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun saveName(id: String, name: String) = prefs.edit().putString(id, name).apply()

    fun getName(id: String): String = prefs.getString(id, null) ?: id.take(8)

    fun loadRegions(onResult: (List<OfflineRegionInfo>) -> Unit) {
        tileStore.getAllTileRegions { expected ->
            val infos = expected.value?.map { region ->
                OfflineRegionInfo(
                    id = region.id,
                    name = getName(region.id),
                    completedCount = region.completedResourceCount,
                    requiredCount = region.requiredResourceCount
                )
            } ?: emptyList()
            mainHandler.post { onResult(infos) }
        }
    }

    fun startDownload(
        id: String,
        name: String,
        bounds: CoordinateBounds,
        styleUri: String,
        minZoom: Byte = 0,
        maxZoom: Byte = 16,
        onProgress: (Float, Long, Long) -> Unit,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ): Cancelable {
        saveName(id, name)

        val descriptor = offlineManager.createTilesetDescriptor(
            TilesetDescriptorOptions.Builder()
                .styleURI(styleUri)
                .minZoom(minZoom)
                .maxZoom(maxZoom)
                .build()
        )

        return tileStore.loadTileRegion(
            id,
            TileRegionLoadOptions.Builder()
                .geometry(boundsToPolygon(bounds))
                .descriptors(listOf(descriptor))
                .acceptExpired(true)
                .networkRestriction(NetworkRestriction.NONE)
                .build(),
            { progress: TileRegionLoadProgress ->
                val pct = if (progress.requiredResourceCount > 0)
                    progress.completedResourceCount.toFloat() / progress.requiredResourceCount.toFloat()
                else 0f
                mainHandler.post { onProgress(pct, progress.completedResourceCount, progress.requiredResourceCount) }
            }
        ) { expected ->
            expected.onValue { mainHandler.post { onComplete() } }
            expected.onError { mainHandler.post { onError(it.message) } }
        }
    }

    fun deleteRegion(id: String, onComplete: () -> Unit) {
        prefs.edit().remove(id).apply()
        tileStore.removeTileRegion(id) { _ -> mainHandler.post { onComplete() } }
    }

    private fun boundsToPolygon(bounds: CoordinateBounds): Polygon {
        val sw = bounds.southwest
        val ne = bounds.northeast
        return Polygon.fromLngLats(listOf(listOf(
            Point.fromLngLat(sw.longitude(), sw.latitude()),
            Point.fromLngLat(ne.longitude(), sw.latitude()),
            Point.fromLngLat(ne.longitude(), ne.latitude()),
            Point.fromLngLat(sw.longitude(), ne.latitude()),
            Point.fromLngLat(sw.longitude(), sw.latitude())
        )))
    }
}
