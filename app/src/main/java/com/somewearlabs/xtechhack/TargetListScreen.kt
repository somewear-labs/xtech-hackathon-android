package com.somewearlabs.xtechhack

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

private val BG = Color(0xBB000000)
private val SURFACE = Color(0x22FFFFFF)
private val TEXT_PRIMARY = Color(0xFFEBEBEB)
private val TEXT_SECONDARY = Color(0xFF888888)
private val TEXT_DIM = Color(0xFF484848)

// State machine: UNKNOWN → CONFIRMED | INACTIVE; CONFIRMED → NEUTRALIZED; terminals: INACTIVE, NEUTRALIZED
private fun validTransitions(state: TargetState?): List<Pair<TargetState, String>> = when (state) {
    TargetState.TARGET_STATE_UNKNOWN    -> listOf(
        TargetState.TARGET_STATE_CONFIRMED   to "CONFIRM",
        TargetState.TARGET_STATE_INACTIVE    to "DISMISS"
    )
    TargetState.TARGET_STATE_CONFIRMED  -> listOf(
        TargetState.TARGET_STATE_NEUTRALIZED to "NEUTRALIZE"
    )
    else -> emptyList()
}

private fun stateColor(state: TargetState?) = when (state) {
    TargetState.TARGET_STATE_CONFIRMED   -> Color(0xFF226FEE)
    TargetState.TARGET_STATE_NEUTRALIZED -> Color(0xFFE4591D)
    TargetState.TARGET_STATE_INACTIVE    -> Color(0xFF9B9B9B)
    else                                 -> Color(0xFF5F666C)
}

private fun stateLabel(state: TargetState?) = when (state) {
    TargetState.TARGET_STATE_CONFIRMED   -> "CONFIRMED"
    TargetState.TARGET_STATE_NEUTRALIZED -> "NEUTRALIZED"
    TargetState.TARGET_STATE_INACTIVE    -> "INACTIVE"
    else                                 -> "UNKNOWN"
}

@Composable
fun TargetListScreen() {
    val selectedTargets by SelectedTargets.selectedTargets.collectAsState()
    val protoTargets by ProtoTargetStore.targets.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .background(BG)
        ) {
            if (selectedTargets.isEmpty() && protoTargets.isEmpty()) {
                EmptyState()
            } else {
                if (protoTargets.isNotEmpty()) {
                    TacticalHeader(count = protoTargets.size)
                }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(protoTargets, key = { it.id }) { target ->
                        ProtoTargetRow(target)
                        HorizontalDivider(color = Color(0xFF1A1A1A), thickness = 0.5.dp)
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
private fun TacticalHeader(count: Int) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "▸",
                color = Color(0xFF5A8A5A),
                fontSize = 9.sp,
                modifier = Modifier.padding(end = 6.dp)
            )
            Text(
                text = "REPORTED TARGETS",
                color = Color(0xFF8A8A8A),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "%02d".format(count),
                color = Color(0xFF5A8A5A),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
        HorizontalDivider(color = Color(0xFF2A2A2A), thickness = 1.dp)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = Color(0xFF8A8A8A),
        fontSize = 10.sp,
        letterSpacing = 1.5.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp)
    )
}

@Composable
private fun ProtoTargetRow(target: TargetResponse) {
    val transitions = validTransitions(target.state)
    var showPicker by remember(target.id) { mutableStateOf(false) }
    val color = stateColor(target.state)
    val loc = target.tracking_location
    val lat = loc?.latitude?.div(1e7) ?: 0.0
    val lng = loc?.longitude?.div(1e7) ?: 0.0

    Column(modifier = Modifier.fillMaxWidth().background(SURFACE)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    ProtoTargetStore.centerOnRequest.tryEmit(
                        com.mapbox.geojson.Point.fromLngLat(lng, lat)
                    )
                }
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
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
            StateBadge(
                state = target.state,
                clickable = transitions.isNotEmpty(),
                onClick = { if (transitions.isNotEmpty()) showPicker = !showPicker }
            )
        }

        if (showPicker && transitions.isNotEmpty()) {
            StatePickerRow(
                transitions = transitions,
                onStateSelected = { newState ->
                    ProtoTargetStore.updateState(target.id, newState)
                    showPicker = false
                }
            )
        }
    }
}

@Composable
private fun StatePickerRow(
    transitions: List<Pair<TargetState, String>>,
    onStateSelected: (TargetState) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x22FFFFFF))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        transitions.forEach { (state, label) ->
            val color = stateColor(state)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(color.copy(alpha = 0.12f))
                    .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .clickable { onStateSelected(state) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = color,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.05.sp
                )
            }
        }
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
private fun StateBadge(state: TargetState?, clickable: Boolean, onClick: () -> Unit) {
    val color = stateColor(state)
    val label = stateLabel(state)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.2f))
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.06.sp)
            if (clickable) {
                Text(" ▾", color = color.copy(alpha = 0.7f), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("No targets", color = TEXT_DIM, fontSize = 13.sp)
    }
}
