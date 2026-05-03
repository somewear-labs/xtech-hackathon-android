package com.somewearlabs.ataklibs.targets

import org.json.JSONObject

data class TargetData(
    val uid: String,
    val label: String,
    val lat: Double,
    val lng: Double,
    val distance: Double? = null
) {
    fun toBytes(): ByteArray = JSONObject()
        .put("uid", uid)
        .put("label", label)
        .put("lat", lat)
        .put("lng", lng)
        .toString()
        .toByteArray(Charsets.UTF_8)
}

val mockTargets = listOf(
    TargetData("alpha-1", "Alpha-1", 34.052235, -118.243683),
    TargetData("bravo-2", "Bravo-2", 36.169941, -115.139832),
    TargetData("charlie-3", "Charlie-3", 40.712776, -74.005974),
    TargetData("delta-4", "Delta-4", 47.606209, -122.332069),
    TargetData("echo-5", "Echo-5", 29.760427, -95.369804)
)
