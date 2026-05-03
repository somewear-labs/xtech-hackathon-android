package com.somewearlabs.xtechhack

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.view.View
import android.widget.ImageButton
import androidx.compose.ui.platform.ComposeView
import com.mapbox.common.MapboxOptions
import com.mapbox.maps.MapView
import com.somewearlabs.ataklibs.App
import com.somewearlabs.ataklibs.AppOptions
import com.somewearlabs.ataklibs.SomewearApp
import android.util.Base64
import com.somewear.gen.TargetResponse
import com.somewear.gen.TargetResponseDeltaList
import com.somewear.gen.TargetState
import com.somewear.gen.TrackingLocationDto
import com.somewearlabs.ataklibs.conversation.ConversationSourceImpl
import com.somewearlabs.ataklibs.extension.useRealm
import com.somewearlabs.ataklibs.model.findMessageByParcelId
import com.somewearlabs.ataklibs.notification.NotificationInfo
import com.somewearlabs.ataklibs.service.ServiceEvent
import com.somewearlabs.ataklibs.ui.SomewearInflaterWrapper
import com.somewearlabs.somewearcore.api.logger
import com.somewearlabs.somewearshared.core.api.AppStateProvider
import com.somewearlabs.somewearshared.core.api.ApplicationState
import com.somewearlabs.uicomponent.util.FullContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import com.somewearlabs.ataklibs.util.HasPluginLifecycleUtil
import com.somewearlabs.ataklibs.util.HasSomewearDevice
import com.somewearlabs.ataklibs.util.HasUserRecords
import com.somewearlabs.ataklibs.util.Scopes
import com.somewearlabs.map.MapController
import com.somewearlabs.map.OfflineMapsManager
import com.somewearlabs.map.OfflineMapsSheet

class MainActivity : ComponentActivity(), AppStateProvider, HasSomewearDevice, HasUserRecords,
    HasPluginLifecycleUtil {

    private lateinit var atakMap: XTechAtakMap
    private var somewearApp: SomewearApp? = null
    private var broadcastReceiver: BroadcastReceiver? = null
    private var mapController: MapController? = null
    private var offlineMapsManager: OfflineMapsManager? = null
    private var rightPanelPx: Double = 0.0

    private val broadcastReceiverFilter = IntentFilter().apply {
        addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
        addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
        addAction(NotificationInfo.UriViewActionTak)
        addAction(NotificationInfo.UriViewAction)
        addAction(ServiceEvent.Exception)
        addAction(SomewearApp.ACTION_FIRMWARE_UPDATE_SUCCESS)
        addAction(SomewearApp.ACTION_BLUETOOTH_ENABLED)
        addAction(SomewearApp.ACTION_PLUGIN_PERMISSION_ACTIVITY_FINISHED)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapboxOptions.accessToken = BuildConfig.MAPBOX_ACCESS_TOKEN
        setContentView(R.layout.activity_main)

        atakMap = XTechAtakMap(findViewById(R.id.mainLayout))
        offlineMapsManager = OfflineMapsManager(this)
        mapController = MapController(findViewById(R.id.mapView))

        rightPanelPx = (340 * resources.displayMetrics.density).toDouble()
        findViewById<ImageButton>(R.id.center_location_fab).setOnClickListener {
            atakMap.centerOnMyLocation(rightInsetPx = rightPanelPx)
        }
        findViewById<ImageButton>(R.id.map_style_button).setOnClickListener {
            atakMap.cycleStyle()
        }
        findViewById<ImageButton>(R.id.offline_maps_button).setOnClickListener {
            OfflineMapsSheet(
                context = this,
                manager = offlineMapsManager!!,
                currentBounds = mapController!!.getCurrentBounds(),
                styleUri = atakMap.getCurrentStyleUri(),
                currentZoom = mapController!!.getCurrentZoom()
            ).show()
        }

        val targetPanel = findViewById<ComposeView>(R.id.target_panel)
        val fragmentContainer = findViewById<android.widget.FrameLayout>(R.id.fragment_container)
        targetPanel.setContent { TargetListScreen() }

        findViewById<ImageButton>(R.id.targets_fab).setOnClickListener {
            val showTargets = targetPanel.visibility == View.GONE
            targetPanel.visibility = if (showTargets) View.VISIBLE else View.GONE
            fragmentContainer.visibility = if (showTargets) View.INVISIBLE else View.VISIBLE
        }

        hideSystemBars()
        requestIgnoreBatteryOptimizations()
        requestPermissions()
    }

    override fun onResume() {
        super.onResume()
        registerBroadcastReceiver()
    }

    override fun onPause() {
        super.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        mapController?.destroy()
        unregisterBroadcastReceiver()
    }

    private fun initApp() {
        if (somewearApp != null) return

        val sharedPrefs = getSharedPreferences("somewear-xtechhack", Context.MODE_PRIVATE)
        val externalId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)

        App.activityPackage = applicationContext.packageName
        App.mainActivityClassName = MainActivity::class.java.name
        App.uriHost = App.ATAK_TEST_HOST

        somewearApp = SomewearApp(
            appOptions = AppOptions(
                pluginContext = this,
                appContext = this,
                externalId = externalId,
                sharedPreferences = sharedPrefs,
                initialCallsign = "XTECH-${externalId.takeLast(4).uppercase()}",
                pluginVersion = "0.0.0.0",
                deviceUid = externalId,
                atakAppVersion = "0.0.0.0",
                versionCode = "xtechhack",
                appId = "xtechhack",
                atakMap = atakMap,
                somewearLifecycleId = "somewear-xtechhack",
                intent
            ),
            atakMap = atakMap,
            fullContext = FullContext(
                presenter = this,
                resourceContext = this
            ),
            packageName = applicationContext.packageName
        )

        logger().debug("SomewearApp created, externalId=$externalId")

        somewearApp!!.start(
            App.container,
            this,
            appVersion = "0.0.0.0",
            fullContext = applicationContext,
            pluginLifecycleUtil
        )

        somewearApp!!.atakBroadcastUpdates
            .onEach { logger().debug("broadcast update: $it") }
            .launchIn(Scopes.main())

        mapController?.bind(somewearApp!!.locationUpdates)
        mapController?.bindProtoTargets(ProtoTargetStore.targets)

        ProtoTargetStore.centerOnRequest
            .onEach { point -> atakMap.centerOn(point.latitude(), point.longitude(), rightPanelPx) }
            .launchIn(Scopes.main())

        somewearApp!!.locationUpdates
            .onEach { logger().debug("Location update: ${it.location.user?.callsign}") }
            .launchIn(Scopes.main())

        atakMap.onStart()
        atakMap.locationUpdates
            ?.onEach { loc -> logger().debug("GPS: lat=${loc?.latitude} lng=${loc?.longitude} acc=${loc?.accuracy}") }
            ?.launchIn(Scopes.main())

        val conversationSource = App.container.getSource<ConversationSourceImpl>(ConversationSourceImpl::class)
        conversationSource?.messageUpdates
            ?.onEach { update ->
                android.util.Log.d("MsgUpdates", "messageUpdates fired: parcelId=${update.parcelId} state=${update.state}")
                val message = conversationSource.useRealm { realm ->
                    realm.findMessageByParcelId(update.parcelId)
                } ?: run {
                    android.util.Log.w("MsgUpdates", "findMessageByParcelId returned null for parcelId=${update.parcelId}")
                    return@onEach
                }

                val decodedTargets = runCatching {
                    decodeTargetBytes(Base64.decode(message.text, Base64.DEFAULT))
                }.getOrElse { emptyList() }

                if (decodedTargets.isNotEmpty()) {
                    decodedTargets.forEach { ProtoTargetStore.upsert(it) }
                    if (ProtoTargetStore.activeConversationId == null) {
                        val convId = conversationSource.useRealm { realm ->
                            realm.findMessageByParcelId(update.parcelId)?.conversation?.id
                        }
                        if (convId != null) ProtoTargetStore.activeConversationId = convId
                    }
                    logger().debug(
                        "Targets decoded: n=${decodedTargets.size} " +
                        decodedTargets.joinToString { "id=${it.id} state=${it.state}" }
                    )
                } else {
                    logger().debug(
                        "Message update (non-target): parcelId=${update.parcelId} " +
                        "state=${update.state} sender=${message.sender?.callsign ?: "self"} " +
                        "text='${message.text}'"
                    )
                }
            }
            ?.launchIn(Scopes.main())

        ProtoTargetStore.stateUpdateRequest
            .onEach { (targetId, newState) ->
                val target = ProtoTargetStore.targets.value.firstOrNull { it.id == targetId } ?: return@onEach
                val convId = ProtoTargetStore.activeConversationId ?: return@onEach
                val conversation = conversationSource?.findConversation(convId) ?: return@onEach
                val updated = TargetResponse(
                    id = target.id,
                    updated_date = target.updated_date,
                    tracking_location = target.tracking_location,
                    state = newState,
                    workspace_id = target.workspace_id
                )
                val bytes = updated.encode()
                val base64Text = Base64.encodeToString(bytes, Base64.DEFAULT)
                conversationSource.sendMessage(base64Text, conversation)
                logger().debug("State update sent: id=$targetId state=$newState")
            }
            .launchIn(Scopes.main())

        somewearApp!!.inflate(
            object : SomewearInflaterWrapper {
                override fun inflate(resId: Int, root: android.view.ViewGroup?, attachToRoot: Boolean) =
                    layoutInflater.inflate(resId, root, attachToRoot)
                override fun inflate(resId: Int, root: android.view.ViewGroup?) =
                    layoutInflater.inflate(resId, root)
            },
            findViewById(R.id.fragment_container)
        )

        somewearApp!!.setupPillOverlayView(atakMap, leftMargin = -10)
        somewearApp!!.setupDebugOverlayView(atakMap, leftMargin = -10, topMargin = 10, "xtech")
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun requestIgnoreBatteryOptimizations() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            })
        }
    }

    private fun requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestPermissions(
                arrayOf(
                    android.Manifest.permission.BLUETOOTH_CONNECT,
                    android.Manifest.permission.BLUETOOTH_SCAN,
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.INTERNET,
                    android.Manifest.permission.RECORD_AUDIO,
                ),
                0
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.all { it == 0 }) {
            initApp()
        }
    }

    private fun registerBroadcastReceiver() {
        if (broadcastReceiver != null) return
        broadcastReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                intent?.let { somewearApp?.onReceive(it) }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(broadcastReceiver, broadcastReceiverFilter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(broadcastReceiver, broadcastReceiverFilter)
        }
    }

    private fun unregisterBroadcastReceiver() {
        broadcastReceiver?.let {
            try { unregisterReceiver(it) } catch (_: IllegalArgumentException) {}
            broadcastReceiver = null
        }
    }

    override val state: StateFlow<ApplicationState>
        get() = TODO("Not yet implemented")
}

private fun decodeTargetBytes(bytes: ByteArray): List<TargetResponse> {
    val b64Preview = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP).take(64)
    android.util.Log.d("decodeTargets", "bytes=${bytes.size} b64prefix=$b64Preview")

    // Try TargetResponseDeltaList first (format sent by target_manager since the delta-compression update).
    // base_target being non-null is the reliable indicator that we parsed a DeltaList rather than
    // noise, because the wire type of field 1 differs between the two messages (LENGTH_DELIMITED
    // sub-message vs. VARINT id), so a raw TargetResponse will never produce a non-null base_target.
    runCatching {
        val batch = TargetResponseDeltaList.ADAPTER.decode(bytes)
        val base = batch.base_target ?: run {
            android.util.Log.d("decodeTargets", "DeltaList: base_target=null, falling through")
            return@runCatching null
        }
        android.util.Log.d("decodeTargets", "DeltaList path: base id=${base.id} state=${base.state} deltas=${batch.deltas.size}")
        val wsId = batch.workspace_id.takeIf { it != 0L } ?: base.workspace_id
        val results = mutableListOf(
            if (wsId != base.workspace_id) base.copy(workspace_id = wsId) else base
        )
        for (d in batch.deltas) {
            val baseLoc = base.tracking_location
            val loc = if (d.location_delta != null) {
                TrackingLocationDto(
                    longitude = (baseLoc?.longitude ?: 0) + d.location_delta.longitudeDelta,
                    latitude  = (baseLoc?.latitude  ?: 0) + d.location_delta.latitudeDelta,
                    altitude  = (baseLoc?.altitude  ?: 0) + d.location_delta.altitudeDelta,
                )
            } else baseLoc
            results += TargetResponse(
                id = base.id + d.id_delta,
                updated_date = d.updated_date ?: base.updated_date,
                tracking_location = loc,
                state = d.state ?: base.state,
                workspace_id = wsId,
            )
        }
        results
    }.getOrNull()?.let { return it }

    // Legacy: single TargetResponse (pre-delta senders).
    runCatching {
        val t = TargetResponse.ADAPTER.decode(bytes)
        android.util.Log.d("decodeTargets", "single TargetResponse: id=${t.id} state=${t.state}")
        if (t.id != 0) listOf(t) else null
    }.getOrElse { e ->
        android.util.Log.w("decodeTargets", "single TargetResponse decode failed: $e")
        null
    }?.let { return it }

    android.util.Log.w("decodeTargets", "both decode paths failed, returning empty")
    return emptyList()
}
