package com.somewearlabs.map

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mapbox.common.Cancelable
import com.mapbox.maps.CoordinateBounds
import com.somewearlabs.xtechhack.R
import java.util.UUID

private const val COLOR_BG_PANEL       = "#1A1A1A"
private const val COLOR_BG_ELEVATED    = "#222222"
private const val COLOR_TEXT_PRIMARY   = "#EBEBEB"
private const val COLOR_TEXT_SECONDARY = "#888888"
private const val COLOR_TEXT_DIM       = "#484848"
private const val COLOR_ACCENT         = "#CCCCCC"   // light gray for primary action text
private const val COLOR_READY          = "#3D9E78"   // muted green — only intentional color
private const val COLOR_DOWNLOADING    = "#C98A28"   // muted amber — only intentional color
private const val COLOR_PARTIAL        = "#555555"
private const val COLOR_DELETE         = "#B84A35"   // muted red

class OfflineMapsSheet(
    private val context: Context,
    private val manager: OfflineMapsManager,
    private val currentBounds: CoordinateBounds,
    private val styleUri: String,
    private val currentZoom: Double
) {
    private val activeDownloads = mutableMapOf<String, Cancelable>()
    private val downloadProgress = mutableMapOf<String, Pair<Long, Long>>()

    private lateinit var adapter: OfflineMapsAdapter
    private lateinit var emptyText: TextView
    private lateinit var regionCountText: TextView
    private var dialog: AlertDialog? = null

    fun show() {
        val view = LayoutInflater.from(context).inflate(R.layout.sheet_offline_maps, null)
        emptyText = view.findViewById(R.id.emptyText)
        regionCountText = view.findViewById(R.id.regionCountText)

        adapter = OfflineMapsAdapter(
            downloadProgress = downloadProgress,
            onDelete = ::confirmDelete,
            onCancel = ::cancelDownload
        )

        view.findViewById<RecyclerView>(R.id.offlineMapsRecycler).apply {
            adapter = this@OfflineMapsSheet.adapter
            layoutManager = LinearLayoutManager(context)
        }

        view.findViewById<TextView>(R.id.downloadCurrentViewBtn).setOnClickListener {
            showNameDialog()
        }

        dialog = AlertDialog.Builder(context)
            .setView(view)
            .setOnDismissListener { activeDownloads.clear() }
            .create()
        dialog?.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog?.show()

        loadRegions()
    }

    private fun loadRegions() {
        manager.loadRegions { regions ->
            adapter.regions = regions
            adapter.notifyDataSetChanged()
            val total = regions.size + activeDownloads.size
            regionCountText.text = if (total == 1) "1 saved" else "$total saved"
            emptyText.visibility =
                if (regions.isEmpty() && activeDownloads.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun showNameDialog() {
        val dp = context.resources.displayMetrics.density.toInt()

        val input = EditText(context).apply {
            hint = "e.g. Forward Base, Grid 4423"
            setHintTextColor(Color.parseColor(COLOR_TEXT_DIM))
            setTextColor(Color.parseColor(COLOR_TEXT_PRIMARY))
            setBackgroundColor(Color.parseColor(COLOR_BG_ELEVATED))
            setPadding(14 * dp, 10 * dp, 14 * dp, 10 * dp)
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(COLOR_BG_PANEL))
            setPadding(18 * dp, 18 * dp, 18 * dp, 8 * dp)
        }

        content.addView(TextView(context).apply {
            text = "Save Map"
            setTextColor(Color.parseColor(COLOR_TEXT_PRIMARY))
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            val bot = (8 * dp)
            setPadding(0, 0, 0, bot)
        })
        content.addView(TextView(context).apply {
            text = "Captures the current map view at zoom level ${currentZoom.toInt()}"
            setTextColor(Color.parseColor(COLOR_TEXT_SECONDARY))
            textSize = 13f
            val bot = (12 * dp)
            setPadding(0, 0, 0, bot)
        })
        content.addView(input)

        AlertDialog.Builder(context)
            .setView(content)
            .setPositiveButton("Download") { _, _ ->
                val name = input.text.toString().trim()
                    .ifBlank { "Map ${System.currentTimeMillis() % 10000}" }
                startDownload(name)
            }
            .setNegativeButton("Cancel", null)
            .create().also { d ->
                d.window?.setBackgroundDrawableResource(android.R.color.transparent)
                d.show()
                d.getButton(AlertDialog.BUTTON_POSITIVE)
                    ?.setTextColor(Color.parseColor(COLOR_ACCENT))
                d.getButton(AlertDialog.BUTTON_NEGATIVE)
                    ?.setTextColor(Color.parseColor(COLOR_TEXT_DIM))
            }
    }

    private fun startDownload(name: String) {
        val id = UUID.randomUUID().toString()
        val zoom = currentZoom.toInt()
        val minZoom = maxOf(0, zoom - 1).toByte()
        val maxZoom = minOf(16, zoom + 3).toByte()

        downloadProgress[id] = Pair(0L, 1L)
        adapter.regions = adapter.regions + OfflineRegionInfo(id, name, 0, 1)
        adapter.notifyDataSetChanged()
        emptyText.visibility = View.GONE

        val cancelable = manager.startDownload(
            id = id,
            name = name,
            bounds = currentBounds,
            styleUri = styleUri,
            minZoom = minZoom,
            maxZoom = maxZoom,
            onProgress = { _, completed, required ->
                downloadProgress[id] = Pair(completed, required)
                val idx = adapter.regions.indexOfFirst { it.id == id }
                if (idx >= 0) {
                    adapter.regions = adapter.regions.toMutableList().also {
                        it[idx] = OfflineRegionInfo(id, name, completed, required)
                    }
                    adapter.notifyItemChanged(idx)
                }
            },
            onComplete = {
                activeDownloads.remove(id)
                downloadProgress.remove(id)
                loadRegions()
                if (dialog?.isShowing == true) {
                    Toast.makeText(context, "\"$name\" ready for offline use", Toast.LENGTH_SHORT).show()
                }
            },
            onError = { error ->
                activeDownloads.remove(id)
                downloadProgress.remove(id)
                adapter.regions = adapter.regions.filter { it.id != id }
                adapter.notifyDataSetChanged()
                if (dialog?.isShowing == true) {
                    Toast.makeText(context, "Download failed: $error", Toast.LENGTH_SHORT).show()
                }
            }
        )
        activeDownloads[id] = cancelable
    }

    private fun cancelDownload(id: String) {
        activeDownloads.remove(id)?.cancel()
        downloadProgress.remove(id)
        manager.deleteRegion(id) { loadRegions() }
    }

    private fun confirmDelete(info: OfflineRegionInfo) {
        val dp = context.resources.displayMetrics.density.toInt()
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(COLOR_BG_PANEL))
            setPadding(18 * dp, 18 * dp, 18 * dp, 8 * dp)
        }
        content.addView(TextView(context).apply {
            text = "Delete \"${info.name}\"?"
            setTextColor(Color.parseColor(COLOR_TEXT_PRIMARY))
            textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            val bot = (8 * dp)
            setPadding(0, 0, 0, bot)
        })
        content.addView(TextView(context).apply {
            text = "This map will no longer be available offline."
            setTextColor(Color.parseColor(COLOR_TEXT_SECONDARY))
            textSize = 13f
        })

        AlertDialog.Builder(context)
            .setView(content)
            .setPositiveButton("Delete") { _, _ ->
                manager.deleteRegion(info.id) { loadRegions() }
            }
            .setNegativeButton("Cancel", null)
            .create().also { d ->
                d.window?.setBackgroundDrawableResource(android.R.color.transparent)
                d.show()
                d.getButton(AlertDialog.BUTTON_POSITIVE)
                    ?.setTextColor(Color.parseColor(COLOR_DELETE))
                d.getButton(AlertDialog.BUTTON_NEGATIVE)
                    ?.setTextColor(Color.parseColor(COLOR_TEXT_DIM))
            }
    }
}

private class OfflineMapsAdapter(
    private val downloadProgress: Map<String, Pair<Long, Long>>,
    private val onDelete: (OfflineRegionInfo) -> Unit,
    private val onCancel: (String) -> Unit
) : RecyclerView.Adapter<OfflineMapsAdapter.ViewHolder>() {

    var regions: List<OfflineRegionInfo> = emptyList()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.mapName)
        val status: TextView = view.findViewById(R.id.mapStatus)
        val progressBar: ProgressBar = view.findViewById(R.id.mapProgressBar)
        val actionBtn: ImageButton = view.findViewById(R.id.mapActionBtn)
        val stripe: View = view.findViewById(R.id.statusStripe)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_offline_map, parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val region = regions[position]
        val progress = downloadProgress[region.id]
        val isDownloading = progress != null

        holder.name.text = region.name

        when {
            isDownloading -> {
                val (completed, required) = progress!!
                val pct = if (required > 0) (completed * 100 / required).toInt() else 0

                holder.stripe.setBackgroundColor(Color.parseColor(COLOR_DOWNLOADING))
                holder.status.text = "Downloading · $pct%"
                holder.status.setTextColor(Color.parseColor(COLOR_DOWNLOADING))

                holder.progressBar.visibility = View.VISIBLE
                holder.progressBar.max = 100
                holder.progressBar.progress = pct
                holder.progressBar.progressTintList =
                    ColorStateList.valueOf(Color.parseColor(COLOR_DOWNLOADING))

                holder.actionBtn.setImageResource(R.drawable.ic_cancel_download)
                holder.actionBtn.setOnClickListener { onCancel(region.id) }
            }
            region.isComplete -> {
                holder.stripe.setBackgroundColor(Color.parseColor(COLOR_READY))
                holder.status.text = "Ready"
                holder.status.setTextColor(Color.parseColor(COLOR_READY))
                holder.progressBar.visibility = View.GONE

                holder.actionBtn.setImageResource(R.drawable.ic_trash)
                holder.actionBtn.setOnClickListener { onDelete(region) }
            }
            else -> {
                val pct = (region.progressFraction * 100).toInt()
                holder.stripe.setBackgroundColor(Color.parseColor(COLOR_PARTIAL))
                holder.status.text = "Partial · $pct%"
                holder.status.setTextColor(Color.parseColor(COLOR_PARTIAL))
                holder.progressBar.visibility = View.GONE

                holder.actionBtn.setImageResource(R.drawable.ic_trash)
                holder.actionBtn.setOnClickListener { onDelete(region) }
            }
        }
    }

    override fun getItemCount() = regions.size
}
