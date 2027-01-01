package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CinematicSequenceOverlay(
    onDismiss: () -> Unit
) {
    var currentScene by remember { mutableStateOf(0) } // 0: Reboot, 1: Hardware Dump, 2: The Turn, 3: Smoke Evasion
    var isPlaying by remember { mutableStateOf(true) }
    var playbackSpeed by remember { mutableStateOf(1.0f) }
    var frameCount by remember { mutableStateOf(0) }
    var sceneProgress by remember { mutableStateOf(0f) }

    // 24 FPS timer loop
    LaunchedEffect(isPlaying, currentScene, playbackSpeed) {
        while (isPlaying) {
            val delayMillis = (41.6f / playbackSpeed).toLong().coerceAtLeast(16L)
            delay(delayMillis)
            frameCount++
            sceneProgress += 0.015f * playbackSpeed
            if (sceneProgress >= 1.0f) {
                sceneProgress = 0f
                currentScene = (currentScene + 1) % 4
            }
        }
    }

    val sceneTitles = listOf(
        "SCENE 1: THE REBOOT",
        "SCENE 2: HARDWARE BRIDGE",
        "SCENE 3: THE TURN",
        "SCENE 4: SMOKE EVASION"
    )

    val sceneSubtitles = listOf(
        "Ninja in black/grey gi & red scarf next to silver trash can. Mask glitching with green matrix code.",
        "Reaches into belt for SanDisk blue USB drive. Slams into gauntlet port -> 'DEBUG COMPLETE'.",
        "Mask green code flashes to aggressive blue grid. Smirks as trash can dissolves into digital ash.",
        "Rapid camera push-in. Backflip smoke bomb evasion. Ninja vanishes; shuriken spins in place."
    )

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.95f))
            .pointerInput(Unit) {} // Keeps taps from reaching the screen behind
            .testTag("cinematic_overlay_container"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(12.dp)
        ) {
            // Top Bar Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Movie,
                        contentDescription = "Cinematic Mode",
                        tint = CyberCrimson,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "CINEMATIC SEQUENCE (24 FPS)",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "FRAME ${String.format("%04d", frameCount % 9999)} | SPEED: ${playbackSpeed}x | 24 FPS ANIME ENGINE",
                            fontFamily = FontFamily.Monospace,
                            color = WarningOrange,
                            fontSize = 9.sp
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { isPlaying = !isPlaying },
                        colors = IconButtonDefaults.iconButtonColors(containerColor = SlateGrey),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("btn_cinematic_play_pause")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Play Pause",
                            tint = CyberCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = onDismiss,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = SlateGrey),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("btn_close_cinematic")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = OffWhite,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Scene Tabs Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val tabLabels = listOf("1: REBOOT", "2: USB DUMP", "3: BLUE GRID", "4: EVASION")
                tabLabels.forEachIndexed { idx, label ->
                    val isSelected = currentScene == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isSelected) CyberCrimson else SlateGrey)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) CyberCyan else Color.Transparent,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable {
                                currentScene = idx
                                sceneProgress = 0f
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = if (isSelected) OffWhite else MutedSlate
                        )
                    }
                }
            }

            // Main Cinematic Viewport Canvas
            Card(
                colors = CardDefaults.cardColors(containerColor = CarbonBlack),
                border = BorderStroke(1.5.dp, CyberCyan.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CinematicAnimeCanvas(
                        currentScene = currentScene,
                        sceneProgress = sceneProgress,
                        frameCount = frameCount
                    )

                    // Overlay HUD Telemetry Text
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    ) {
                        // Top Left Title
                        Column(modifier = Modifier.align(Alignment.TopStart)) {
                            Text(
                                text = sceneTitles[currentScene],
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = CyberCyan,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        // Top Right Progress Bar
                        Column(
                            modifier = Modifier.align(Alignment.TopEnd),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = "${(sceneProgress * 100).toInt()}%",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = WarningOrange,
                                fontSize = 11.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            LinearProgressIndicator(
                                progress = { sceneProgress },
                                modifier = Modifier
                                    .width(90.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = CyberCyan,
                                trackColor = SlateGrey
                            )
                        }

                        // Bottom Caption Banner
                        Text(
                            text = sceneSubtitles[currentScene],
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OffWhite,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                                .border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Bottom Diagnostics & Interactive Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SlateGrey, RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                Text(
                    text = "AESTHETIC: Cel-Shaded Anime | 24fps",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = SuccessGreen,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "VFX: Parchment Scrolls, Neon Matrix, Shuriken Spin",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = MutedSlate
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            playbackSpeed = when (playbackSpeed) {
                                1.0f -> 0.5f
                                0.5f -> 2.0f
                                else -> 1.0f
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack),
                        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.weight(1f).height(36.dp)
                    ) {
                        Text(
                            text = "${playbackSpeed}x SPEED",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = CyberCyan
                        )
                    }

                    Button(
                        onClick = {
                            sceneProgress = 0f
                            currentScene = (currentScene + 1) % 4
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyberCrimson),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.weight(1f).height(36.dp)
                    ) {
                        Text(
                            text = "NEXT SCENE",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = OffWhite,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CinematicAnimeCanvas(
    currentScene: Int,
    sceneProgress: Float,
    frameCount: Int
) {
    Canvas(
        modifier = Modifier.fillMaxSize()
    ) {
        val width = size.width
        val height = size.height

        // 1. Cyberpunk Anime Background (Dark Slate / Charcoal Gradient)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF080B10),
                    Color(0xFF121824),
                    Color(0xFF0D111A)
                )
            )
        )

        // 2. Ancient Floating Japanese Parchment Scrolls
        val kanjiChars = listOf("鋼", "鈴", "鐵", "忍", "影", "術")
        kanjiChars.forEachIndexed { index, kanji ->
            val angle = (frameCount * 0.02f) + (index * 1.04f)
            val scrollX = (width * 0.15f) + (index % 3) * (width * 0.35f) + sin(angle) * 15f
            val scrollY = (height * 0.15f) + (index / 3) * (height * 0.45f) + cos(angle) * 20f

            // Parchment scroll rectangle
            drawRoundRect(
                color = Color(0xFFD4A359).copy(alpha = 0.25f),
                topLeft = Offset(scrollX - 25f, scrollY - 45f),
                size = Size(50f, 90f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            // Scroll metallic roller ends
            drawRect(
                color = Color(0xFF8C6226).copy(alpha = 0.5f),
                topLeft = Offset(scrollX - 28f, scrollY - 50f),
                size = Size(56f, 8f)
            )
            drawRect(
                color = Color(0xFF8C6226).copy(alpha = 0.5f),
                topLeft = Offset(scrollX - 28f, scrollY + 42f),
                size = Size(56f, 8f)
            )
        }

        // 3. Falling Matrix Data Streams
        for (i in 0..12) {
            val streamX = (i * (width / 12f)) + 10f
            val speed = 8f + (i % 5) * 4f
            val streamY = ((frameCount * speed) + i * 80f) % (height + 100f) - 50f

            val colorStream = if (currentScene == 2 || currentScene == 3) {
                Color(0xFF00E5FF) // Neon Blue in scenes 3 and 4
            } else {
                Color(0xFF00FF66) // Green Matrix code in scenes 1 and 2
            }

            drawCircle(
                color = colorStream.copy(alpha = 0.4f),
                center = Offset(streamX, streamY),
                radius = 3f
            )
            drawLine(
                color = colorStream.copy(alpha = 0.25f),
                start = Offset(streamX, streamY - 40f),
                end = Offset(streamX, streamY),
                strokeWidth = 2f
            )
        }

        // --- SCENE SPECIFIC RENDERING ---
        when (currentScene) {
            0 -> renderScene1Reboot(width, height, sceneProgress, frameCount)
            1 -> renderScene2HardwareBridge(width, height, sceneProgress, frameCount)
            2 -> renderScene3TheTurn(width, height, sceneProgress, frameCount)
            3 -> renderScene4SmokeEvasion(width, height, sceneProgress, frameCount)
        }
    }
}

// SCENE 1: THE REBOOT
private fun DrawScope.renderScene1Reboot(
    width: Float,
    height: Float,
    progress: Float,
    frameCount: Int
) {
    val centerX = width * 0.45f
    val centerY = height * 0.52f

    // 1. Silver Trash Can
    val trashX = width * 0.72f
    val trashY = height * 0.55f
    drawRoundRect(
        color = Color(0xFF94A3B8), // Metallic silver
        topLeft = Offset(trashX - 35f, trashY - 60f),
        size = Size(70f, 120f),
        cornerRadius = CornerRadius(8f, 8f)
    )
    // Trash can ribs/rim
    drawLine(
        color = Color(0xFFCBD5E1),
        start = Offset(trashX - 38f, trashY - 55f),
        end = Offset(trashX + 38f, trashY - 55f),
        strokeWidth = 6f
    )
    drawLine(
        color = Color(0xFF64748B),
        start = Offset(trashX - 35f, trashY),
        end = Offset(trashX + 35f, trashY),
        strokeWidth = 3f
    )

    // 2. Ninja Body (Black & Grey Gi)
    drawRoundRect(
        color = Color(0xFF1E293B),
        topLeft = Offset(centerX - 45f, centerY - 20f),
        size = Size(90f, 130f),
        cornerRadius = CornerRadius(16f, 16f)
    )

    // Flowing Red Scarf / Ribbon
    val scarfWave = sin(frameCount * 0.15f) * 12f
    val scarfPath = Path().apply {
        moveTo(centerX + 15f, centerY - 50f)
        quadraticTo(centerX + 60f + scarfWave, centerY - 60f, centerX + 110f + scarfWave, centerY - 30f)
        quadraticTo(centerX + 60f + scarfWave, centerY - 40f, centerX + 15f, centerY - 40f)
        close()
    }
    drawPath(scarfPath, color = Color(0xFFDC2626))

    // Ninja Head
    drawCircle(
        color = Color(0xFF0F172A),
        center = Offset(centerX, centerY - 70f),
        radius = 36f
    )

    // Forearm Wiping Mask Motion
    val wipeArmY = centerY - 65f + sin(progress * 12f) * 8f
    drawLine(
        color = Color(0xFF334155),
        start = Offset(centerX - 50f, centerY - 10f),
        end = Offset(centerX + 10f, wipeArmY),
        strokeWidth = 14f,
        cap = StrokeCap.Round
    )

    // Unstable Glitching Green Matrix Code Face Mask
    val glitchFlicker = (frameCount % 4 == 0)
    val maskColor = if (glitchFlicker) Color(0xFF00FF66) else Color(0xFF00CC55)

    drawRoundRect(
        color = maskColor,
        topLeft = Offset(centerX - 24f, centerY - 72f),
        size = Size(48f, 26f),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = 3f)
    )

    // Glitch matrix code characters on mask
    val matrixLines = listOf("0101", "1010", "ERR!", "0x7F")
    matrixLines.forEachIndexed { idx, code ->
        drawRect(
            color = maskColor.copy(alpha = 0.7f),
            topLeft = Offset(centerX - 20f + (idx % 2) * 20f, centerY - 70f + (idx / 2) * 10f),
            size = Size(14f, 6f)
        )
    }

    // Dazed Aura Sparks
    for (sp in 0..5) {
        val sparkAngle = (frameCount * 0.1f) + sp * 1.0f
        val sx = centerX + cos(sparkAngle) * 50f
        val sy = (centerY - 70f) + sin(sparkAngle) * 35f
        drawCircle(
            color = Color(0xFF00FF66).copy(alpha = 0.6f),
            center = Offset(sx, sy),
            radius = 3f
        )
    }
}

// SCENE 2: HARDWARE BRIDGE (SanDisk USB & Gauntlet)
private fun DrawScope.renderScene2HardwareBridge(
    width: Float,
    height: Float,
    progress: Float,
    frameCount: Int
) {
    val centerX = width * 0.5f
    val centerY = height * 0.5f

    // Ninja Gauntlet Forearm
    drawRoundRect(
        color = Color(0xFF334155),
        topLeft = Offset(centerX - 100f, centerY - 30f),
        size = Size(200f, 60f),
        cornerRadius = CornerRadius(12f, 12f)
    )
    drawRoundRect(
        color = Color(0xFF64748B),
        topLeft = Offset(centerX - 60f, centerY - 25f),
        size = Size(120f, 50f),
        cornerRadius = CornerRadius(8f, 8f),
        style = Stroke(width = 3f)
    )

    // Gauntlet Metallic Port
    val portX = centerX + 10f
    val portY = centerY
    drawRect(
        color = Color(0xFF00E5FF),
        topLeft = Offset(portX - 15f, portY - 18f),
        size = Size(30f, 36f),
        style = Stroke(width = 2.5f)
    )

    // Glowing Neon-Blue SanDisk USB Drive inserting into Port
    val usbOffset = (1f - progress.coerceAtMost(0.4f) / 0.4f) * 80f
    val usbX = portX + usbOffset
    drawRoundRect(
        color = Color(0xFF00E5FF), // Neon Blue USB
        topLeft = Offset(usbX - 12f, portY - 12f),
        size = Size(24f, 24f),
        cornerRadius = CornerRadius(4f, 4f)
    )
    drawRect(
        color = Color(0xFFE2E8F0),
        topLeft = Offset(usbX - 22f, portY - 8f),
        size = Size(10f, 16f)
    )

    // Electric Arc Sparks upon slamming
    if (progress > 0.35f) {
        for (arc in 0..7) {
            val a = arc * 0.8f + frameCount * 0.2f
            val ex = portX + cos(a) * 30f
            val ey = portY + sin(a) * 30f
            drawLine(
                color = Color(0xFF00E5FF),
                start = Offset(portX, portY),
                end = Offset(ex, ey),
                strokeWidth = 2f
            )
        }
    }

    // Holographic Progress Bar "DEBUG COMPLETE"
    if (progress > 0.3f) {
        val barWidth = 260f
        val barHeight = 24f
        val barX = centerX - barWidth / 2f
        val barY = centerY - 110f

        // Container frame
        drawRoundRect(
            color = Color(0xFF00E5FF).copy(alpha = 0.3f),
            topLeft = Offset(barX, barY),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(12f, 12f)
        )
        drawRoundRect(
            color = Color(0xFF00E5FF),
            topLeft = Offset(barX, barY),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(12f, 12f),
            style = Stroke(width = 2f)
        )

        // Fill bar
        val fillProgress = ((progress - 0.3f) / 0.6f).coerceIn(0f, 1f)
        drawRoundRect(
            color = Color(0xFF00E5FF),
            topLeft = Offset(barX + 3f, barY + 3f),
            size = Size((barWidth - 6f) * fillProgress, barHeight - 6f),
            cornerRadius = CornerRadius(10f, 10f)
        )

        // Flashing "DEBUG COMPLETE" text box indicator
        if (fillProgress >= 0.95f) {
            drawRoundRect(
                color = Color(0xFF00FF66),
                topLeft = Offset(centerX - 80f, barY - 45f),
                size = Size(160f, 32f),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
    }
}

// SCENE 3: THE TURN (Neon-Blue Grid & Ash Dissolve)
private fun DrawScope.renderScene3TheTurn(
    width: Float,
    height: Float,
    progress: Float,
    frameCount: Int
) {
    val centerX = width * 0.42f
    val centerY = height * 0.52f

    // 1. Silver Trash Can Dissolving into Digital Ash
    val trashX = width * 0.72f
    val trashY = height * 0.55f
    val ashAlpha = (1f - progress * 1.2f).coerceIn(0f, 1f)

    if (ashAlpha > 0.05f) {
        drawRoundRect(
            color = Color(0xFF94A3B8).copy(alpha = ashAlpha),
            topLeft = Offset(trashX - 35f, trashY - 60f),
            size = Size(70f, 120f),
            cornerRadius = CornerRadius(8f, 8f)
        )
    }

    // Floating Digital Ash Particles
    for (p in 0..25) {
        val particleProgress = (progress + p * 0.04f) % 1.0f
        val px = trashX + sin(p * 2.5f + frameCount * 0.05f) * 45f
        val py = trashY - particleProgress * 160f
        drawRect(
            color = Color(0xFF00E5FF).copy(alpha = (1f - particleProgress)),
            topLeft = Offset(px, py),
            size = Size(4f, 4f)
        )
    }

    // 2. Ninja Head & Body
    drawRoundRect(
        color = Color(0xFF1E293B),
        topLeft = Offset(centerX - 45f, centerY - 20f),
        size = Size(90f, 130f),
        cornerRadius = CornerRadius(16f, 16f)
    )

    // Red Scarf
    val scarfPath = Path().apply {
        moveTo(centerX + 15f, centerY - 50f)
        quadraticTo(centerX + 70f, centerY - 65f, centerX + 120f, centerY - 25f)
        quadraticTo(centerX + 65f, centerY - 35f, centerX + 15f, centerY - 40f)
        close()
    }
    drawPath(scarfPath, color = Color(0xFFDC2626))

    // Ninja Head
    drawCircle(
        color = Color(0xFF0F172A),
        center = Offset(centerX, centerY - 70f),
        radius = 36f
    )

    // Solid Aggressive Neon-Blue Grid Mask
    drawRoundRect(
        color = Color(0xFF00E5FF),
        topLeft = Offset(centerX - 24f, centerY - 72f),
        size = Size(48f, 26f),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = 3f)
    )

    // Grid Mesh lines
    for (g in 1..3) {
        drawLine(
            color = Color(0xFF00E5FF),
            start = Offset(centerX - 24f + g * 12f, centerY - 72f),
            end = Offset(centerX - 24f + g * 12f, centerY - 46f),
            strokeWidth = 1.5f
        )
    }

    // Sharp Narrowed Eyes with Confident Smirk Line
    drawLine(
        color = Color(0xFF00E5FF),
        start = Offset(centerX - 16f, centerY - 82f),
        end = Offset(centerX - 4f, centerY - 80f),
        strokeWidth = 3.5f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFF00E5FF),
        start = Offset(centerX + 4f, centerY - 80f),
        end = Offset(centerX + 16f, centerY - 82f),
        strokeWidth = 3.5f,
        cap = StrokeCap.Round
    )
}

// SCENE 4: SMOKE EVASION & SPINNING SHURIKEN
private fun DrawScope.renderScene4SmokeEvasion(
    width: Float,
    height: Float,
    progress: Float,
    frameCount: Int
) {
    val centerX = width * 0.5f
    val centerY = height * 0.5f

    // Camera Push In zoom factor
    val cameraZoom = 1.0f + progress * 0.6f

    // 1. Backflip Ninja Arc (visible early in scene, then disappears into smoke)
    if (progress < 0.45f) {
        val flipAngle = progress * 720f
        val flipY = centerY - sin(progress * PI.toFloat()) * 120f

        drawCircle(
            color = Color(0xFF1E293B),
            center = Offset(centerX * cameraZoom - (width * (cameraZoom - 1f) / 2f), flipY),
            radius = 30f
        )
        // Red scarf trailing
        drawLine(
            color = Color(0xFFDC2626),
            start = Offset(centerX, flipY),
            end = Offset(centerX - 60f, flipY + 30f),
            strokeWidth = 8f
        )
    }

    // 2. Smoke Bomb Explosion Cloud (Puff of dark grey smoke)
    if (progress > 0.2f) {
        val smokeExpansion = ((progress - 0.2f) * 2.5f).coerceIn(0f, 1.5f)
        val smokeAlpha = if (progress > 0.75f) (1f - (progress - 0.75f) * 4f).coerceAtLeast(0.3f) else 0.85f

        for (s in 0..12) {
            val angle = s * 0.5f
            val distance = smokeExpansion * (70f + (s % 4) * 30f)
            val sx = centerX + cos(angle) * distance
            val sy = centerY + sin(angle) * distance
            val radius = 45f + smokeExpansion * 35f

            drawCircle(
                color = Color(0xFF2A3441).copy(alpha = smokeAlpha),
                center = Offset(sx, sy),
                radius = radius
            )
            drawCircle(
                color = Color(0xFF1E2631).copy(alpha = smokeAlpha * 0.8f),
                center = Offset(sx - 10f, sy - 10f),
                radius = radius * 0.8f
            )
        }
    }

    // 3. Glowing Chinese Star (Shuriken) Spinning perfectly in place
    if (progress > 0.4f) {
        val shurikenRotation = frameCount * 18f // Fast spinning rotation
        val shurikenAlpha = ((progress - 0.4f) * 3f).coerceIn(0f, 1f)

        val starRadius = 55f
        val path = Path().apply {
            for (i in 0..3) {
                val a = Math.toRadians((shurikenRotation + i * 90).toDouble()).toFloat()
                val innerA = Math.toRadians((shurikenRotation + i * 90 + 45).toDouble()).toFloat()

                val outerX = centerX + cos(a) * starRadius
                val outerY = centerY + sin(a) * starRadius
                val innerX = centerX + cos(innerA) * (starRadius * 0.35f)
                val innerY = centerY + sin(innerA) * (starRadius * 0.35f)

                if (i == 0) {
                    moveTo(outerX, outerY)
                } else {
                    lineTo(outerX, outerY)
                }
                lineTo(innerX, innerY)
            }
            close()
        }

        // Shuriken neon trail aura
        drawCircle(
            color = Color(0xFF00E5FF).copy(alpha = 0.3f * shurikenAlpha),
            center = Offset(centerX, centerY),
            radius = starRadius * 1.3f
        )

        // Metallic Cyan Shuriken Body
        drawPath(
            path = path,
            color = Color(0xFF00E5FF).copy(alpha = shurikenAlpha)
        )
        drawPath(
            path = path,
            color = Color(0xFFE2E8F0).copy(alpha = shurikenAlpha),
            style = Stroke(width = 2.5f)
        )

        // Center Gold Ring
        drawCircle(
            color = Color(0xFFFFB300).copy(alpha = shurikenAlpha),
            center = Offset(centerX, centerY),
            radius = 12f
        )
        drawCircle(
            color = Color(0xFF0F172A).copy(alpha = shurikenAlpha),
            center = Offset(centerX, centerY),
            radius = 6f
        )
    }
}
