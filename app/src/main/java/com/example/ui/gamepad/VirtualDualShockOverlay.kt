package com.example.ui.gamepad

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.input.ControllerInputBus
import com.example.model.SpadButtonBit
import com.example.model.VirtualPadLayout
import com.example.ui.theme.LocalConsolePalette
import kotlin.math.roundToInt

/**
 * Translucent on-screen DualShock 4 touch overlay with PPSSPP-style drag/scale/opacity editing,
 * also reusable as the full-screen Fallback Landscape DualShock 4 Touch Controller Mode.
 */
@Composable
fun VirtualDualShockOverlay(
    layout: VirtualPadLayout,
    isFullScreenMode: Boolean,
    onUpdateLayout: (VirtualPadLayout) -> Unit,
    onClose: () -> Unit
) {
    if (isFullScreenMode) {
        BackHandler { onClose() }
    }

    val palette = LocalConsolePalette.current
    var isEditingLayout by remember { mutableStateOf(false) }
    var draftLayout by remember(layout) { mutableStateOf(layout) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isFullScreenMode) {
                    Modifier.background(
                        Brush.verticalGradient(listOf(Color(0xFF040B1A), Color(0xFF08142C), Color(0xFF030712)))
                    )
                } else {
                    Modifier
                }
            )
            .safeDrawingPadding()
            .padding(14.dp)
            .testTag("virtual_dualshock_overlay")
    ) {
        // Top DualShock 4 Light-Bar + Shoulder Bumpers (L1 / R1) + Edit / Close controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ShoulderButton(label = "L1", bit = SpadButtonBit.L1, opacity = draftLayout.opacity)

            // Center Light-Bar & PPSSPP-style Customize Toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.glassSurfaceElevated.copy(alpha = 0.88f))
                    .border(1.5.dp, palette.accent, RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accent)
                )
                OutlinedButton(
                    onClick = {
                        if (isEditingLayout) {
                            onUpdateLayout(draftLayout)
                        }
                        isEditingLayout = !isEditingLayout
                    },
                    modifier = Modifier.height(34.dp).testTag("vpad_edit_layout_button")
                ) {
                    Text(
                        text = if (isEditingLayout) "Save Layout" else "Edit Layout",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier.height(34.dp).testTag("vpad_close_button")
                ) {
                    Text(if (isFullScreenMode) "Exit Pad" else "Hide", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }

            ShoulderButton(label = "R1", bit = SpadButtonBit.R1, opacity = draftLayout.opacity)
        }

        // PPSSPP-style Scale & Opacity Customizer Bar
        if (isEditingLayout) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.56f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.glassSurfaceElevated)
                    .border(1.5.dp, palette.accent, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "PPSSPP-Style Gamepad Layout Editor",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = "Drag the D-Pad or Face Buttons cluster to reposition",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Scale ${(draftLayout.scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.width(86.dp))
                    Slider(
                        value = draftLayout.scale,
                        onValueChange = { draftLayout = draftLayout.copy(scale = it) },
                        valueRange = 0.65f..1.40f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Alpha ${(draftLayout.opacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.width(86.dp))
                    Slider(
                        value = draftLayout.opacity,
                        onValueChange = { draftLayout = draftLayout.copy(opacity = it) },
                        valueRange = 0.28f..1.0f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        draftLayout = VirtualPadLayout(visible = true)
                        onUpdateLayout(draftLayout)
                    }) {
                        Text("Reset Default", color = Color.White)
                    }
                    Button(
                        onClick = {
                            onUpdateLayout(draftLayout)
                            isEditingLayout = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF021022))
                    ) {
                        Text("Apply & Save")
                    }
                }
            }
        }

        // Left Cluster: D-Pad + Virtual Analog Thumbstick
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset { IntOffset(draftLayout.dpadOffsetX.roundToInt(), draftLayout.dpadOffsetY.roundToInt()) }
                .scale(draftLayout.scale)
                .alpha(draftLayout.opacity)
                .then(
                    if (isEditingLayout) {
                        Modifier.pointerInput(Unit) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                draftLayout = draftLayout.copy(
                                    dpadOffsetX = (draftLayout.dpadOffsetX + drag.x).coerceIn(-60f, 220f),
                                    dpadOffsetY = (draftLayout.dpadOffsetY + drag.y).coerceIn(-180f, 40f)
                                )
                            }
                        }
                    } else Modifier
                ),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // D-Pad Cross
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PadActionButton("▲", SpadButtonBit.DPAD_UP, Color(0xFF8EC5FF), enabled = !isEditingLayout)
                Row(horizontalArrangement = Arrangement.spacedBy(38.dp)) {
                    PadActionButton("◀", SpadButtonBit.DPAD_LEFT, Color(0xFF8EC5FF), enabled = !isEditingLayout)
                    PadActionButton("▶", SpadButtonBit.DPAD_RIGHT, Color(0xFF8EC5FF), enabled = !isEditingLayout)
                }
                PadActionButton("▼", SpadButtonBit.DPAD_DOWN, Color(0xFF8EC5FF), enabled = !isEditingLayout)
            }

            // Left Analog Stick
            AnalogThumbstick(enabled = !isEditingLayout)
        }

        // Right Cluster: Authentic PlayStation △ ○ ✕ □ Diamond
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset { IntOffset(draftLayout.faceOffsetX.roundToInt(), draftLayout.faceOffsetY.roundToInt()) }
                .scale(draftLayout.scale)
                .alpha(draftLayout.opacity)
                .then(
                    if (isEditingLayout) {
                        Modifier.pointerInput(Unit) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                draftLayout = draftLayout.copy(
                                    faceOffsetX = (draftLayout.faceOffsetX + drag.x).coerceIn(-220f, 60f),
                                    faceOffsetY = (draftLayout.faceOffsetY + drag.y).coerceIn(-180f, 40f)
                                )
                            }
                        }
                    } else Modifier
                )
        ) {
            PadActionButton("△", SpadButtonBit.TRIANGLE, Color(0xFF34E8B6), enabled = !isEditingLayout)
            Row(horizontalArrangement = Arrangement.spacedBy(42.dp)) {
                PadActionButton("□", SpadButtonBit.SQUARE, Color(0xFFE07BFF), enabled = !isEditingLayout)
                PadActionButton("○", SpadButtonBit.CIRCLE, Color(0xFFFF5A79), enabled = !isEditingLayout)
            }
            PadActionButton("✕", SpadButtonBit.CROSS, Color(0xFF4CC3FF), enabled = !isEditingLayout)
        }
    }
}

@Composable
private fun PadActionButton(
    symbol: String,
    bit: Int,
    accent: Color,
    enabled: Boolean
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (pressed) accent.copy(alpha = 0.45f) else Color(0xCC0D182F))
            .border(2.dp, if (pressed) Color.White else accent.copy(alpha = 0.85f), CircleShape)
            .pointerInput(enabled, bit) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        pressed = true
                        ControllerInputBus.dispatchVirtualButton(bit, true)
                        tryAwaitRelease()
                        pressed = false
                        ControllerInputBus.dispatchVirtualButton(bit, false)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            color = accent,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ShoulderButton(label: String, bit: Int, opacity: Float) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .alpha(opacity)
            .clip(RoundedCornerShape(12.dp))
            .background(if (pressed) Color(0xFF00A8FF).copy(alpha = 0.55f) else Color(0xCC0E1A33))
            .border(1.5.dp, Color(0xFF60A5FA), RoundedCornerShape(12.dp))
            .pointerInput(bit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        ControllerInputBus.dispatchVirtualButton(bit, true)
                        tryAwaitRelease()
                        pressed = false
                        ControllerInputBus.dispatchVirtualButton(bit, false)
                    }
                )
            }
            .padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

@Composable
private fun AnalogThumbstick(enabled: Boolean) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    val maxRadius = 36f

    Box(
        modifier = Modifier
            .size(86.dp)
            .clip(CircleShape)
            .background(Color(0x990A1428))
            .border(1.5.dp, Color(0x8860A5FA), CircleShape)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragEnd = {
                        knobX = 0f
                        knobY = 0f
                        ControllerInputBus.dispatchVirtualStick(0f, 0f)
                    },
                    onDragCancel = {
                        knobX = 0f
                        knobY = 0f
                        ControllerInputBus.dispatchVirtualStick(0f, 0f)
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        knobX = (knobX + drag.x).coerceIn(-maxRadius, maxRadius)
                        knobY = (knobY + drag.y).coerceIn(-maxRadius, maxRadius)
                        ControllerInputBus.dispatchVirtualStick(knobX / maxRadius, knobY / maxRadius)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(knobX.roundToInt(), knobY.roundToInt()) }
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(0xFF1F3B6D))
                .border(2.dp, Color(0xFF00A8FF), CircleShape)
        )
    }
}
