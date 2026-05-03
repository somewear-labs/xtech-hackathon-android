package com.somewearlabs.xtechhack

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.somewear.gen.TargetResponse
import com.somewear.gen.TargetState
import com.somewearlabs.ataklibs.targets.SelectedTargets
import com.somewearlabs.ataklibs.targets.TargetData

private val BG = Color(0xCC000000)
private val SURFACE = Color(0x22FFFFFF)
private val TEXT_PRIMARY = Color(0xFFEBEBEB)
private val TEXT_SECONDARY = Color(0xFF888888)
private val TEXT_DIM = Color(0xFF484848)

@Composable
fun TargetListScreen(
    protoTargets: List<TargetResponse> = emptyList()
) {
    val selectedTargets by SelectedTargets.selectedTargets.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BG)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TargetHeader(
                selectedCount = selectedTargets.size,
                protoCount = protoTargets.size
            )
            HorizontalDivider(color = Color(0xFF2E2E2E))

            if (selectedTargets.isEmpty() && protoTargets.isEmpty()) {
                EmptyState()
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (protoTargets.isNotEmpty()) {
                        item {
                            SectionLabel("REPORTED TARGETS (${protoTargets.size})")
                        }
                        items(protoTargets) { target ->
                            ProtoTargetRow(target)
                            HorizontalDivider(color = Color(0xFF1A1A1A), thickness = 0.5.dp)
                        }
                    }

                    if (selectedTargets.isNotEmpty()) {
                        item {
                            SectionLabel("SELECTED ON MAP (${selectedTargets.size})")
                        }
                        items(selectedTargets, key = { it.uid }) { target ->
                            SelectedTargetRow(target)
                            HorizontalDivider(color = Color(0xFF1A1A1A), thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetHeader(selectedCount: Int, protoCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF222222))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Targets", color = TEXT_PRIMARY, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        val total = selectedCount + protoCount
        Text(
            if (total == 1) "1 active" else "$total active",
            color = TEXT_DIM,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = TEXT_DIM,
        fontSize = 10.sp,
        letterSpacing = 0.08.sp,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun ProtoTargetRow(target: TargetResponse) {
    val stateColor = stateColor(target.state)
    val loc = target.tracking_location
    val lat = loc?.latitude?.div(1e7) ?: 0.0
    val lng = loc?.longitude?.div(1e7) ?: 0.0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SURFACE)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(stateColor)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                "ID ${target.id}",
                color = TEXT_PRIMARY,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "%.5f, %.5f".format(lat, lng),
                color = TEXT_SECONDARY,
                fontSize = 11.sp
            )
        }
        StateBadge(target.state)
    }
}

@Composable
private fun SelectedTargetRow(target: TargetData) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SURFACE)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Color(0xFFFF4444))
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(target.label, color = TEXT_PRIMARY, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "%.5f, %.5f".format(target.lat, target.lng),
                color = TEXT_SECONDARY,
                fontSize = 11.sp
            )
        }
        target.distance?.let { dist ->
            Text(
                if (dist < 1000) "${dist.toInt()} m" else "${"%.1f".format(dist / 1000)} km",
                color = TEXT_SECONDARY,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun StateBadge(state: TargetState?) {
    val (label, color) = when (state) {
        TargetState.TARGET_STATE_ACTIVE     -> "ACTIVE"     to Color(0xFF3D9E78)
        TargetState.TARGET_STATE_ACQUIRED   -> "ACQUIRED"   to Color(0xFF4A90D9)
        TargetState.TARGET_STATE_LOST       -> "LOST"       to Color(0xFFC98A28)
        TargetState.TARGET_STATE_NEUTRALIZED -> "NEUTRALIZED" to Color(0xFF888888)
        TargetState.TARGET_STATE_INACTIVE   -> "INACTIVE"   to Color(0xFF555555)
        else                                -> "UNKNOWN"    to Color(0xFF484848)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.2f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(label, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.06.sp)
    }
}

@Composable
private fun EmptyState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("No targets", color = TEXT_DIM, fontSize = 13.sp)
    }
}

private fun stateColor(state: TargetState?) = when (state) {
    TargetState.TARGET_STATE_ACTIVE      -> Color(0xFF3D9E78)
    TargetState.TARGET_STATE_ACQUIRED    -> Color(0xFF4A90D9)
    TargetState.TARGET_STATE_LOST        -> Color(0xFFC98A28)
    TargetState.TARGET_STATE_NEUTRALIZED -> Color(0xFF888888)
    TargetState.TARGET_STATE_INACTIVE    -> Color(0xFF555555)
    else                                 -> Color(0xFF484848)
}
