package com.example.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.StarHalf
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.NinjaOverlayService
import com.example.R
import com.example.data.BrainReply
import com.example.data.CompanionProfile
import com.example.data.PickedFile
import com.example.data.SavedSwitch
import com.example.data.SlangTerm
import com.example.data.ninjaRoams
import com.example.ui.theme.*
import com.example.voice.Talker

private class Tab(val name: String, @param:DrawableRes val icon: Int)

private val TABS = listOf(
    Tab("Dojo", R.drawable.ic_nav_dojo),
    Tab("Ops", R.drawable.ic_nav_ops),
    Tab("BioSync", R.drawable.ic_nav_biosync),
    Tab("Vault", R.drawable.ic_nav_vault),
    Tab("Tactical", R.drawable.ic_nav_tactical),
)

/** The bars above and below every tab. Look.Gold gives them the gold look of the Dojo. */
internal val BAR_LOOK = Look.Star

@Composable
fun CompanionApp(
    viewModel: CompanionViewModel = viewModel(),
    summons: MutableState<Boolean> = remember { mutableStateOf(false) }
) {
    LaunchedEffect(summons.value) {
        if (summons.value) {
            summons.value = false
            viewModel.summon.call(Talker.Ninja)
        }
    }
    val profile by viewModel.profile.collectAsState()
    val slangList by viewModel.allSlang.collectAsState()
    val scavengerDrops by viewModel.scavengerDrops.collectAsState()
    val scavengerPoints by viewModel.scavengerPoints.collectAsState()
    val isSick by viewModel.isSick.collectAsState()
    val isEmpActive by viewModel.isEmpActive.collectAsState()
    val isSmokeActive by viewModel.isSmokeActive.collectAsState()
    val isFocusActive by viewModel.isFocusActive.collectAsState()

    var selectedTab by remember { mutableStateOf(0) }
    var showEmergencyDialog by remember { mutableStateOf(false) }
    var showAddSlangDialog by remember { mutableStateOf(false) }
    var showWipeConfirmDialog by remember { mutableStateOf(false) }
    var showCinematicSequence by rememberSaveable { mutableStateOf(false) }

    // Flash-screen effect when EMP is triggered
    val flashAlpha by animateFloatAsState(
        targetValue = if (isEmpActive) 1f else 0f,
        animationSpec = tween(durationMillis = 300, easing = LinearEasing),
        label = "flash_alpha"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        if (isSmokeActive) {
            // Smoke bomb fake overlay screen
            DummySmokeScreen(onDismiss = { /* Automatically handled by ViewModel timer */ })
        } else {
            Scaffold(
                topBar = {
                    Wear(BAR_LOOK) {
                        TopBar(
                            profile = profile,
                            scavengerPoints = scavengerPoints,
                            isFocusActive = isFocusActive,
                            onScanEnvironment = { viewModel.spawnScavengerStars() },
                            onEmergency = { showEmergencyDialog = true }
                        )
                    }
                },
                bottomBar = {
                    Wear(BAR_LOOK) {
                        TabBar(selectedTab) { selectedTab = it }
                    }
                },
                containerColor = Night
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            slideInHorizontally { width -> width / 2 } + fadeIn() togetherWith
                                    slideOutHorizontally { width -> -width / 2 } + fadeOut()
                        },
                        label = "tab_content_animation"
                    ) { targetTab ->
                        when (targetTab) {
                            0 -> DojoTab(
                                viewModel = viewModel,
                                profile = profile,
                                slangList = slangList,
                                onAddSlang = { showAddSlangDialog = true },
                                isSick = isSick,
                                onToggleSick = { viewModel.toggleSickMode() },
                                onPlayCinematic = { showCinematicSequence = true }
                            )
                            1 -> OpsTab(viewModel = viewModel)
                            2 -> BioSyncTab(viewModel = viewModel)
                            3 -> Box(Modifier.ignoresCoveredTaps()) { VaultTab(viewModel = viewModel) }
                            4 -> TacticalTab(viewModel = viewModel)
                        }
                    }

                    // Floating Scavenger stars drops
                    scavengerDrops.forEachIndexed { idx, (rx, ry) ->
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val starScale by rememberInfiniteTransition(label = "").animateFloat(
                                initialValue = 0.8f,
                                targetValue = 1.2f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(1000, easing = EaseInOutCirc),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "star_scale"
                            )

                            IconButton(
                                onClick = { viewModel.collectScavengerStar(idx) },
                                modifier = Modifier
                                    .absoluteOffset(x = (maxWidth - 48.dp) * rx, y = (maxHeight - 48.dp) * ry)
                                    .size(48.dp)
                                    .scale(starScale)
                                    .testTag("scavenger_star_$idx")
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.star_six),
                                    contentDescription = "Scavenger Star",
                                    modifier = Modifier
                                        .drawBehind { flare(center, 24.dp.toPx(), 24.dp.toPx(), Gold.copy(alpha = 0.9f)) }
                                        .size(36.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // EMP White flash overlay
        if (flashAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = flashAlpha))
            )
        }

        // The cutscene
        if (showCinematicSequence) {
            CinematicSequenceOverlay(
                onDismiss = { showCinematicSequence = false }
            )
        }

        // The ninja on the big stage
        SummonStage(viewModel.summon)

        // Emergency Dialog Menu
        if (showEmergencyDialog) {
            ForgedDialog(
                title = "CRITICAL INTRUSION RESPONSE",
                onDismiss = { showEmergencyDialog = false },
                decoration = {
                    Art(R.drawable.star_six, AbsoluteAlignment.TopRight, 87.dp, x = 16.dp, y = (-22).dp)
                    Art(R.drawable.cord_beads, AbsoluteAlignment.BottomLeft, 58.dp, x = (-5).dp, y = 5.dp)
                }
            ) {
                DialogText("Execute standard defensive and self-destruct protocols instantly.")
                Gap(18.dp)
                ForgedButton(
                    "Deploy Smoke Bomb Screen",
                    SmokeForge,
                    onClick = {
                        viewModel.triggerSmokeBomb()
                        showEmergencyDialog = false
                    },
                    modifier = Modifier.fillMaxWidth().testTag("btn_smoke_bomb"),
                    icon = painterResource(R.drawable.ic_smoke),
                    iconTint = Color(0xFF7FE3A4),
                    centered = false
                )
                Gap(10.dp)
                ForgedButton(
                    "EMP Public Wi-Fi Lockdown",
                    EmpForge,
                    onClick = {
                        viewModel.triggerEmpGrenade()
                        showEmergencyDialog = false
                    },
                    modifier = Modifier.fillMaxWidth().testTag("btn_emp_grenade"),
                    icon = rememberVectorPainter(Icons.Filled.Bolt),
                    iconTint = SuccessGreen,
                    centered = false
                )
                Gap(10.dp)
                ForgedButton(
                    "CODE RED",
                    CodeRedForge,
                    onClick = {
                        showWipeConfirmDialog = true
                        showEmergencyDialog = false
                    },
                    modifier = Modifier.fillMaxWidth().testTag("btn_code_red"),
                    icon = painterResource(R.drawable.ic_siren),
                    iconTint = Color(0xFFFF7068),
                    subLabel = "(Shred memory registers)",
                    centered = false
                )
                Gap(6.dp)
                TextAction("CANCEL", { showEmergencyDialog = false }, Modifier.align(Alignment.CenterHorizontally))
            }
        }

        // Wipe Confirmation Dialog
        if (showWipeConfirmDialog) {
            ForgedDialog(
                title = "PERMANENT CLEANSE?",
                onDismiss = { showWipeConfirmDialog = false }
            ) {
                DialogText("Are you sure? This will wipe the SQLite Room database logs, clear all learned slang, reset your progression, erase your keys, the memory you imported, everything the keyboard has saved and the debug drops on this phone, and execute a high-entropy shred of all temporary local caches. Copies you have shared stay where they are. This cannot be undone.")
                Gap(18.dp)
                ForgedButton(
                    "ERASE MEMORY",
                    CodeRedForge,
                    onClick = {
                        viewModel.executeEmergencyWipe()
                        showWipeConfirmDialog = false
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Gap(6.dp)
                TextAction("CANCEL", { showWipeConfirmDialog = false }, Modifier.align(Alignment.CenterHorizontally))
            }
        }

        // Add Slang Dialog
        if (showAddSlangDialog) {
            var term by remember { mutableStateOf("") }
            var definition by remember { mutableStateOf("") }

            ForgedDialog(
                title = "TEACH NINJA SLANG",
                onDismiss = { showAddSlangDialog = false },
                look = Look.Gold
            ) {
                ForgedTextField(term, { term = it }, "Custom Slang Phrase", Modifier.fillMaxWidth().testTag("input_slang_term"))
                Gap(12.dp)
                ForgedTextField(definition, { definition = it }, "Definition / Meaning", Modifier.fillMaxWidth().testTag("input_slang_def"))
                Gap(18.dp)
                ForgedButton(
                    "SYNC SLANG",
                    CarbonGoldForge,
                    onClick = {
                        if (term.isNotBlank() && definition.isNotBlank()) {
                            viewModel.addCustomSlang(term, definition)
                            showAddSlangDialog = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Gap(6.dp)
                TextAction("CANCEL", { showAddSlangDialog = false }, Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

// --- THE BARS AROUND EVERY TAB ---
@Composable
private fun TopBar(
    profile: CompanionProfile,
    scavengerPoints: Int,
    isFocusActive: Boolean,
    onScanEnvironment: () -> Unit,
    onEmergency: () -> Unit
) {
    val isGold = LocalLook.current == Look.Gold
    val sides = Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))

    Column(Modifier.fillMaxWidth()) {
        // Behind the phone's clock. Darker than the title, so that the big star seems to slide under it.
        Box(
            Modifier
                .fillMaxWidth()
                .background(if (isGold) Color(0xFF0F1316) else Color(0xFF111417))
                .windowInsetsTopHeight(WindowInsets.statusBars)
        )
        Box(Modifier.fillMaxWidth()) {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(if (isGold) Color(0xFF0F1316) else Color(0xFF1E2124))
                        .then(sides)
                        .height(58.dp)
                ) {
                    Row(
                        // Keeps clear of the emergency button, and of the big star.
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = if (isGold) 56.dp else 84.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(if (isGold) R.drawable.ic_title_cash else R.drawable.ic_title_seal),
                            contentDescription = null,
                            tint = if (isGold) Color(0xFFD9393F) else Coral,
                            modifier = Modifier.size(25.dp)
                        )
                        Text(
                            "OMNI NINJA",
                            Modifier.shrinkToFit(),
                            color = if (isGold) Color.White else Coral,
                            fontFamily = if (isGold) Rajdhani else RobotoCondensed,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isGold) 28.sp else 23.5.sp,
                            style = LocalTextStyle.current.copy(shadow = textGlow(LampRed.copy(alpha = if (isGold) 0.7f else 0.35f), 9.dp))
                        )
                    }
                    IconButton(
                        onClick = onEmergency,
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).testTag("emergency_trigger")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_alert),
                            contentDescription = "Emergency Menu",
                            tint = Color(0xFFF7544F),
                            modifier = Modifier
                                .drawBehind { flare(center, 20.dp.toPx(), 20.dp.toPx(), LampRed.copy(alpha = 0.3f)) }
                                .size(27.dp)
                        )
                    }
                }
                StatusHeader(
                    profile = profile,
                    scavengerPoints = scavengerPoints,
                    isFocusActive = isFocusActive,
                    onScanEnvironment = onScanEnvironment,
                    modifier = sides
                )
            }
            if (!isGold) Art(R.drawable.star_corner, AbsoluteAlignment.TopLeft, 83.dp)
        }
    }
}

@Composable
fun StatusHeader(
    profile: CompanionProfile,
    scavengerPoints: Int,
    isFocusActive: Boolean,
    onScanEnvironment: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isGold = LocalLook.current == Look.Gold
    val modeColor = if (isFocusActive) Color(0xFFFF6B70) else SuccessGreen
    val font = if (isGold) Inconsolata else RobotoCondensed

    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(if (isGold) listOf(Color(0xFF1C2125), Color(0xFF181D21)) else listOf(Color(0xFF262E34), Color(0xFF1E252A))))
            .drawBehind {
                val line = 1.2.dp.toPx()
                drawRect(SteelEdge, Offset(0f, size.height - line), Size(size.width, line))
                if (isGold) {
                    drawRect(SteelEdge, size = Size(size.width, line))
                } else {
                    flare(Offset(size.width * 0.5f, 0f), size.width * 0.42f, 7.dp.toPx(), LampRed.copy(alpha = 0.45f))
                    drawRect(Brush.horizontalGradient(listOf(SteelEdge, Color(0xFFE0474B), Color(0xFFE0474B), SteelEdge)), size = Size(size.width, line * 1.3f))
                }
            }
            .then(modifier)
    ) {
        if (!isGold) {
            // The cord runs behind the search button, so it is hung from the middle of that button.
            Box(Modifier.matchParentSize()) {
                Image(
                    painterResource(R.drawable.cord_star),
                    contentDescription = null,
                    modifier = Modifier.align(AbsoluteAlignment.CenterRight).offset(y = 2.5.dp).requiredSize(103.3.dp, 75.9.dp)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 70.dp)
                .padding(start = if (isGold) 18.dp else 15.dp, end = if (isGold) 12.dp else 7.6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (isGold) 7.dp else 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .drawBehind { flare(center, size.width * 1.4f, size.width * 1.4f, modeColor.copy(alpha = 0.3f)) }
                            .size(10.dp)
                            .background(modeColor, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isFocusActive) "FOCUS: ACTIVE" else "MODE: MONITORING",
                        modifier = Modifier.shrinkToFit(),
                        color = modeColor,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isGold) 18.8.sp else 14.3.sp,
                        style = LocalTextStyle.current.copy(shadow = textGlow(modeColor.copy(alpha = 0.45f), 8.dp))
                    )
                }
                Text(
                    text = "Stars: ${profile.totalStars} | Rank: Level ${(profile.totalStars / 1000) + 1}",
                    modifier = Modifier.shrinkToFit(),
                    fontFamily = font,
                    fontWeight = FontWeight.Medium,
                    fontSize = if (isGold) 16.5.sp else 15.7.sp,
                    color = Snow
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = buildAnnotatedString {
                    append("Scavenge: ")
                    withStyle(SpanStyle(color = Gold, fontWeight = FontWeight.Bold)) { append("$scavengerPoints") }
                },
                fontFamily = font,
                fontWeight = FontWeight.Medium,
                fontSize = if (isGold) 17.7.sp else 15.8.sp,
                color = if (isGold) Gold else Snow
            )
            IconButton(
                onClick = onScanEnvironment,
                modifier = Modifier.testTag("scan_star_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Scan",
                    tint = if (isGold) Gold else Color(0xFFC9CED2),
                    modifier = Modifier
                        .size(if (isGold) 36.dp else 34.dp)
                        .background(Color(0xFF1B2125), CircleShape)
                        .border(1.2.dp, Color(0xFF50585D), CircleShape)
                        .padding(7.dp)
                )
            }
        }
    }
}

@Composable
private fun TabBar(selectedTab: Int, onSelect: (Int) -> Unit) {
    val isGold = LocalLook.current == Look.Gold

    Column(
        Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .background(Brush.verticalGradient(listOf(Color(0xFF1D2227), Color(0xFF171B1F))))
                .drawBehind { drawRect(SteelEdge, size = Size(size.width, 1.dp.toPx())) }
                .selectableGroup()
        ) {
            TABS.forEachIndexed { index, tab ->
                val isOpen = selectedTab == index
                val color = if (!isOpen) SteelQuiet else if (isGold) Gold else Color(0xFF5FE996)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .drawBehind {
                            if (!isOpen) return@drawBehind
                            val line = 2.2.dp.toPx()
                            if (isGold) {
                                clipRect { flare(Offset(center.x, 0f), size.width * 0.75f, size.height * 0.95f, Gold.copy(alpha = 0.28f)) }
                                drawRect(Gold, size = Size(size.width, line))
                            } else {
                                drawRect(Brush.verticalGradient(listOf(Color(0xFF24503A), Color(0xFF252B2C), Color(0xFF5A2428))))
                                drawRect(Color(0xFF4FDB88), size = Size(size.width, line))
                                drawRect(Color(0xFFEF5350), Offset(0f, size.height - line), Size(size.width, line))
                            }
                        }
                        .selectable(isOpen, role = Role.Tab) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        Modifier.padding(horizontal = 2.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            painterResource(tab.icon),
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier
                                .drawBehind { if (isOpen) flare(center, size.width, size.width, color.copy(alpha = 0.3f)) }
                                .size(24.dp)
                        )
                        Text(
                            tab.name,
                            Modifier.shrinkToFit(),
                            color = color,
                            fontFamily = if (isGold) Inconsolata else RobotoCondensed,
                            fontWeight = FontWeight.Medium,
                            fontSize = if (isGold) 16.8.sp else 13.8.sp,
                            // Lines of the same height keep the bar from jumping when the look changes.
                            lineHeight = 17.5.sp,
                            style = LocalTextStyle.current.copy(
                                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                            )
                        )
                    }
                    if (isOpen && !isGold) {
                        // Matching the tab keeps the star out of the bar's height, which would otherwise grow to the
                        // picture's own size on a screen with few pixels.
                        Box(Modifier.matchParentSize()) {
                            Art(R.drawable.star_small, AbsoluteAlignment.TopRight, 27.dp, x = (-2).dp, y = (-8).dp)
                        }
                    }
                }
            }
        }
    }
}

// --- DIALOGS ---

/** A steel dialog. Its [decoration] may stick out over the edges. */
@Composable
private fun ForgedDialog(
    title: String,
    onDismiss: () -> Unit,
    look: Look = Look.Star,
    decoration: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Wear(look) {
            // The dialog's window reaches past the card, so a tap beside the card has to close it here.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .ignoresCoveredTaps()
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 26.dp, vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                val shape = RoundedCornerShape(10.dp)
                Box(Modifier.widthIn(max = 340.dp).pointerInput(Unit) { detectTapGestures { } }) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Brush.verticalGradient(listOf(SteelTop, SteelBottom)), shape)
                            .border(1.4.dp, Color(0xFF5A6166), shape)
                    )
                    CornerPlate(AbsoluteAlignment.TopLeft, 35.dp)
                    CornerPlate(AbsoluteAlignment.BottomRight, 35.dp)
                    Column(Modifier.fillMaxWidth().padding(start = 23.dp, end = 23.dp, top = 24.dp, bottom = 10.dp)) {
                        Row(
                            // Leaves room for what hangs over the top right corner.
                            modifier = Modifier.padding(end = 52.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (look == Look.Star) {
                                Icon(painterResource(R.drawable.ic_alert), contentDescription = null, tint = Color(0xFFF7544F), modifier = Modifier.size(28.dp))
                            }
                            Text(
                                title,
                                color = look.accent,
                                fontFamily = look.headingFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                lineHeight = 23.sp
                            )
                        }
                        Gap(13.dp)
                        content()
                    }
                    decoration()
                }
            }
        }
    }
}

@Composable
private fun DialogText(text: String) {
    Text(text, color = Snow, fontFamily = RobotoCondensed, fontSize = 16.5.sp, lineHeight = 20.sp)
}

/** With [isSecret] the text is hidden and keyboards do not learn from it. */
@Composable
internal fun ForgedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    isSecret: Boolean = false,
    onSend: (() -> Unit)? = null
) {
    val look = LocalLook.current
    val style = TextStyle(color = Snow, fontFamily = Inconsolata, fontWeight = FontWeight.Medium, fontSize = 16.5.sp)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        // A label stays above the text. The chat box has no room for one.
        label = if (onSend == null) ({ Text(hint, fontFamily = Inconsolata, fontWeight = FontWeight.Medium) }) else null,
        placeholder = if (onSend != null) ({ Text(hint, style = style.copy(color = Mist)) }) else null,
        textStyle = style,
        shape = RoundedCornerShape(7.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SteelPit,
            unfocusedContainerColor = SteelPit,
            focusedBorderColor = look.accent,
            unfocusedBorderColor = Color(0xFF5A6166),
            focusedLabelColor = look.accent,
            unfocusedLabelColor = Mist,
            cursorColor = look.accent
        ),
        visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = when {
            isSecret -> KeyboardOptions(keyboardType = KeyboardType.Password)
            onSend != null -> KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send)
            else -> KeyboardOptions(KeyboardCapitalization.Sentences)
        },
        keyboardActions = if (onSend == null) KeyboardActions.Default else KeyboardActions(onSend = { onSend() })
    )
}

// --- DUMMY OVERLAY SCREENS FOR ACTIONS ---
@Composable
fun DummySmokeScreen(onDismiss: () -> Unit) {
    Wear(Look.Star) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(Color(0xFF242B31), Night)))
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    Image(painterResource(R.drawable.cloud_big), contentDescription = "Smoke Bomb", modifier = Modifier.size(240.dp, 103.dp))
                    Image(
                        painterResource(R.drawable.cloud_big),
                        contentDescription = null,
                        modifier = Modifier.offset(x = 130.dp, y = 78.dp).size(140.dp, 60.dp).scale(-1f, 1f)
                    )
                }
                Gap(72.dp)
                Text(
                    "SMOKE BOMB ACTIVE",
                    fontFamily = RobotoCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    color = Coral
                )
                Gap(12.dp)
                Body(
                    "Financial records and sensitive tabs have been hidden automatically in background vaults. Standard weather screen fallback initialized.",
                    textAlign = TextAlign.Center
                )
                Gap(32.dp)
                CircularProgressIndicator(color = Coral)
            }
        }
    }
}

@Composable
fun NinjaOverlayButton() {
    val context = LocalContext.current
    val isOnScreen by NinjaOverlayService.isOnScreen.collectAsState()
    val permissionPage = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // The page never reports what was chosen on it, so look at the permission itself.
        if (Settings.canDrawOverlays(context)) NinjaOverlayService.startService(context)
    }

    ForgedButton(
        if (isOnScreen) "STOP NINJA OVERLAY" else "ACTIVATE NINJA OVERLAY",
        GoldPlateForge,
        onClick = {
            if (isOnScreen) {
                NinjaOverlayService.stopService(context)
            } else if (Settings.canDrawOverlays(context)) {
                NinjaOverlayService.startService(context)
            } else {
                permissionPage.launch(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
    Gap(16.dp)

    val mute = remember { SavedSwitch.ninjaMuted(context) }
    val isMuted by mute.changes.collectAsState(mute.isOn)
    SwitchRow(
        "Mute the ninja",
        if (isMuted) "Floats over your other apps without a sound." else "Floats over your other apps and makes noise.",
        isMuted,
        { mute.isOn = !isMuted },
        Modifier.testTag("switch_mute_ninja")
    )
    Gap(12.dp)
    SavedSwitchRow(
        remember { ninjaRoams(context) },
        "Let him roam",
        "He runs, trains and throws stars along the edge of the screen and on the rim of the Ninja Seek keyboard. Off, he stays where you put him.",
        "switch_ninja_roams"
    )
}

/** The page every tab lies on: its look, and in the gold look the Japanese patterns behind the cards. */
@Composable
private fun TabPage(look: Look, art: @Composable BoxScope.() -> Unit = {}, content: @Composable () -> Unit) {
    Wear(look) {
        Box(Modifier.fillMaxSize()) {
            art()
            content()
        }
    }
}

/** A page of cards that scrolls. */
@Composable
private fun CardPage(look: Look, art: @Composable BoxScope.() -> Unit = {}, cards: @Composable ColumnScope.() -> Unit) {
    TabPage(look, art) {
        val isGold = look == Look.Gold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = look.pageMargin, vertical = if (isGold) 24.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (isGold) 24.dp else 14.dp),
            content = cards
        )
    }
}

// --- TAB 1: DOJO TAB (Companion progression & Slang Lexicon & training) ---
@Composable
fun DojoTab(
    viewModel: CompanionViewModel,
    profile: CompanionProfile,
    slangList: List<SlangTerm>,
    onAddSlang: () -> Unit,
    isSick: Boolean,
    onToggleSick: () -> Unit,
    onPlayCinematic: () -> Unit = {}
) {
    val isMaskEquipped by viewModel.isMaskEquipped.collectAsState()
    val isSashEquipped by viewModel.isSashEquipped.collectAsState()

    TabPage(
        look = Look.Gold,
        art = {
            Art(R.drawable.pattern_leaf, AbsoluteAlignment.TopLeft, 210.dp, Modifier.scale(-1f, -1f), alpha = 0.22f, x = (-60).dp)
            Art(R.drawable.pattern_waves_top, AbsoluteAlignment.TopRight, 210.dp, alpha = 0.22f, x = 60.dp)
            Art(R.drawable.pattern_waves_bottom, AbsoluteAlignment.BottomLeft, 210.dp, alpha = 0.22f, x = (-40).dp)
        }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = Look.Gold.pageMargin, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item {
                // Dojo Avatar and adaptive gear
                ForgedCard(
                    padding = PaddingValues(vertical = 20.dp),
                    art = { Art(R.drawable.pattern_waves_top, AbsoluteAlignment.TopRight, 210.dp, alpha = 0.10f, x = 78.dp, y = (-35).dp) }
                ) {
                    TitlePlate("THE CHRONO-DOJO", arrows = true)
                    Gap(10.dp)
                    val isAway = profile.boundaryUntil > System.currentTimeMillis()
                    DojoStage(isMaskEquipped, isSick, isAway) { NinjaPortrait(isSashEquipped, isSick, isAway) }
                    Gap(18.dp)
                    Column(Modifier.padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Omni Ninja (Age ${profile.age})",
                            modifier = Modifier.shrinkToFit(),
                            fontFamily = Inconsolata,
                            fontWeight = FontWeight.Bold,
                            color = Snow,
                            fontSize = 26.8.sp
                        )
                        Gap(8.dp)
                        Text(
                            text = "Current Outfit: Active Encrypted Gi\n${if (isSashEquipped) "+ Red Sash " else ""}(Mask ${if (isMaskEquipped) "ON" else "OFF"})",
                            fontFamily = Inconsolata,
                            fontWeight = FontWeight.Medium,
                            color = Mist,
                            fontSize = 19.6.sp,
                            lineHeight = 25.sp,
                            textAlign = TextAlign.Center
                        )
                        Gap(36.dp)

                        // Boundary Status Card if "Kick rocks" was run
                        if (profile.boundaryUntil > System.currentTimeMillis()) {
                            SunkenBox(edge = Coral.copy(alpha = 0.6f)) {
                                Label("KICKED ROCKS BOUNDARY ACTIVE", color = Coral)
                                Gap(4.dp)
                                Body("Ninja is currently meditating in deep space. Click below to recall.")
                                Gap(12.dp)
                                ForgedButton("RECALL COMPANION", CarbonGoldForge, { viewModel.clearBoundaryRetreat() }, Modifier.align(Alignment.CenterHorizontally))
                            }
                            Gap(18.dp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            ForgedButton(
                                if (isSick) "SOLVE SICK DIAG" else "TEST CODE RED DIAG",
                                if (isSick) CarbonGoldForge else HazardForge,
                                onToggleSick,
                                Modifier.weight(1f)
                            )
                            ForgedButton(
                                "CINEMATIC 24FPS",
                                NeonForge,
                                onPlayCinematic,
                                Modifier.weight(1f).testTag("btn_play_cinematic_main"),
                                icon = painterResource(R.drawable.ic_clapper),
                                iconSize = 16.dp
                            )
                        }
                        Gap(18.dp)
                        SummonButtons(viewModel.summon)
                        Gap(18.dp)
                        NinjaOverlayButton()
                        Gap(6.dp)
                    }
                }
            }

            item {
                ForgedButton(
                    "ANIME CINEMATIC SEQUENCE",
                    RedPlateForge,
                    onPlayCinematic,
                    Modifier.fillMaxWidth().testTag("btn_play_cinematic_card"),
                    icon = painterResource(R.drawable.ic_clapper),
                    iconSize = 20.dp
                )
            }

            item { VoiceCard() }

            item {
                ForgedCard(art = { Art(R.drawable.pattern_leaf, AbsoluteAlignment.BottomRight, 210.dp, alpha = 0.22f, x = 45.dp, y = 35.dp) }) {
                    Heading("DOJO TRAINING ROOM")
                    Gap(8.dp)
                    Body("Quiz yourself on professional linux, git, and AI topics.")
                    Gap(20.dp)
                    CardDivider()
                    Gap(18.dp)
                    Heading("GEAR CONFIG", Modifier.align(Alignment.CenterHorizontally))
                    Gap(14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        ForgedButton(if (isMaskEquipped) "REMOVE MASK" else "EQUIP MASK", SmallSteelForge, { viewModel.toggleMask() }, Modifier.weight(1f))
                        ForgedButton(if (isSashEquipped) "REMOVE RED SASH" else "EQUIP RED SASH", CarbonRedForge, { viewModel.toggleSash() }, Modifier.weight(1f))
                    }
                }
            }

            item {
                // Slang Lexicon List Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Heading("SLANG LEXICON (${slangList.size})", Modifier.weight(1f))
                    ForgedButton(
                        "Teach Slang",
                        CarbonGoldForge,
                        onAddSlang,
                        Modifier.atMostHalf().testTag("btn_add_slang"),
                        icon = rememberVectorPainter(Icons.Filled.Add),
                        iconSize = 18.dp
                    )
                }
            }

            // List slang terms
            items(slangList) { slang ->
                ForgedCard {
                    Label(slang.term, color = Gold)
                    Gap(4.dp)
                    Body(slang.definition)
                }
            }
        }
    }
}

/** The ninja in his ring. The sash is a picture of its own on top, so that it can come off. */
@Composable
private fun NinjaPortrait(isSashEquipped: Boolean, isSick: Boolean, isAway: Boolean) {
    Box(contentAlignment = Alignment.Center) {
        Image(
            painterResource(R.drawable.dojo_ring),
            contentDescription = "Omni Ninja",
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1080f / 967f)
                .drawWithContent {
                    drawContent()
                    // Where the gold ring is in the picture.
                    val middle = Offset(size.width * 0.4971f, size.height * 0.4969f)
                    val ring = size.width * 0.2752f
                    if (isSick) {
                        drawCircle(WarningOrange.copy(alpha = 0.25f), ring, middle, style = Stroke(16.dp.toPx()))
                        drawCircle(WarningOrange, ring, middle, style = Stroke(5.dp.toPx()))
                    }
                    if (isAway) drawCircle(Color.Black.copy(alpha = 0.78f), ring - 2.5.dp.toPx(), middle)
                }
        )
        if (isSashEquipped && !isAway) {
            Image(
                painterResource(R.drawable.dojo_sash),
                contentDescription = "Red sash",
                modifier = Modifier.align(BiasAlignment(0.6961f, -0.1253f)).fillMaxWidth(0.3176f).aspectRatio(343f / 185f)
            )
        }
        // "Kick rocks" visual boundary shield overlay
        if (isAway) Heading("BOUNDS", color = Coral)
    }
}

// --- TAB 2: OPS TAB (Chat + Call Advocacy + Admin co-pilot) ---
@Composable
fun OpsTab(viewModel: CompanionViewModel) {
    val messages by viewModel.chatMessages.collectAsState()
    val isChatLoading by viewModel.isChatLoading.collectAsState()
    val isConsentActive by viewModel.isCallConsentActive.collectAsState()
    val callNotes by viewModel.callNotes.collectAsState()
    val audioMode by viewModel.audioOutputMode.collectAsState()
    val postCallReport by viewModel.postCallReport.collectAsState()

    val currentDoc by viewModel.currentDocumentName.collectAsState()
    val docSummary by viewModel.scannedDocSummary.collectAsState()
    val adminStep by viewModel.adminStep.collectAsState()
    val isSensitiveDoc by viewModel.isSensitiveDoc.collectAsState()
    val cloudStop by viewModel.cloudStop.collectAsState()
    val callProblem by viewModel.callProblem.collectAsState()
    val scanProblem by viewModel.scanProblem.collectAsState()
    val checker by viewModel.checker.collectAsState()
    val opinions by viewModel.opinions.collectAsState()
    val chatBrain by viewModel.chatBrain.collectAsState()
    val chatChoices by viewModel.chatChoices.collectAsState()

    var chatInput by remember { mutableStateOf("") }

    CardPage(Look.Star) {
        // Active Call Advocacy Row
        ForgedCard(
            plates = AllCorners - AbsoluteAlignment.TopRight,
            art = { Art(R.drawable.seal_ronin_ninja, AbsoluteAlignment.TopRight, 34.dp, alpha = 0.85f, x = (-14).dp, y = 11.dp) }
        ) {
            Heading("BLOCK 1: CALL ADVOCACY PIPELINE", Modifier.padding(end = 40.dp))
            Gap(14.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ForgedButton(
                    if (isConsentActive) "DISCONNECT CALL" else "START SECURE CALL",
                    if (isConsentActive) HotChromeForge else ChromeForge,
                    { viewModel.toggleCallConsent() },
                    Modifier.weight(1f, fill = false).testTag("btn_call_consent")
                )
                Spacer(Modifier.width(12.dp))

                // Tactical delivery toggle (Star vs Lock Pad)
                IconTile(
                    icon = if (audioMode == "Audio") rememberVectorPainter(Icons.AutoMirrored.Filled.StarHalf) else painterResource(R.drawable.ic_gold_lock),
                    description = "Output Mode",
                    onClick = { viewModel.toggleAudioOutputMode() },
                    // The lock has its own colours.
                    tint = if (audioMode == "Audio") Gold else Color.Unspecified
                )
            }

            if (isConsentActive) {
                Gap(14.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ForgedButton("Flag Stamp", SmallChromeForge, { viewModel.flagTimestampNote() }, Modifier.weight(1f).testTag("btn_flag_timestamp"))
                    ForgedButton(
                        "End & Extract",
                        SmallChromeForge,
                        { viewModel.simulatePostCallProcessing() },
                        Modifier.weight(1.2f).testTag("btn_summarize_call"),
                        enabled = cloudStop == null
                    )
                }
                cloudStop?.let { OfflineNotice("${it.reason}. Call summaries need an AI in the cloud.") }
                callProblem?.let { OfflineNotice(it) }

                // Display call stream highlights
                if (callNotes.isNotEmpty()) {
                    Gap(10.dp)
                    Note("Live Highlight Feed:")
                    callNotes.forEach { note -> Body(note, Modifier.padding(top = 4.dp)) }
                }
            }

            postCallReport?.let { report ->
                Gap(14.dp)
                SunkenBox {
                    Label("POST-CALL EXTRACTION COMPLETED:", color = Coral)
                    Gap(8.dp)
                    Body(report)
                }
            }
        }

        // Administrative automation co-pilot
        ForgedCard(
            plates = AllCorners,
            art = {
                Art(R.drawable.cloud_big, AbsoluteAlignment.TopRight, 78.dp, alpha = 0.55f, x = (-9).dp, y = 7.dp)
                Art(R.drawable.cloud_small, AbsoluteAlignment.TopRight, 43.dp, alpha = 0.55f, x = (-1).dp, y = 58.dp)
            }
        ) {
            Heading("BLOCK 2: HEAVY ADMIN CO-PILOT", Modifier.padding(end = 40.dp))
            Gap(6.dp)
            Body("Scan massive fine print and bypass administrative bottlenecks.")
            Gap(16.dp)
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> file?.let(viewModel::scanFile) }
            ForgedButton(
                "SCAN MY OWN FILE",
                ChromeForge,
                { picker.launch(arrayOf(PickedFile.PDF, PickedFile.PICTURES)) },
                Modifier.fillMaxWidth().testTag("btn_scan_file"),
                enabled = cloudStop == null
            )
            Gap(8.dp)
            Note("A PDF or a photo of a letter. The whole file goes to your AI. With Claude, every page costs a little.")
            Gap(14.dp)
            Note("Or try it out without a real document:")
            Gap(8.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                ForgedButton(
                    "Aflac Claim Form",
                    GreenChromeForge,
                    { viewModel.triggerDocumentScan("Aflac Injury Claim Form.pdf") },
                    Modifier.weight(1f).testTag("btn_scan_aflac"),
                    enabled = cloudStop == null
                )
                ForgedButton(
                    "25-Pg Lease PDF",
                    RedChromeForge,
                    { viewModel.triggerDocumentScan("25-Page Lease Agreement.pdf") },
                    Modifier.weight(1f).testTag("btn_scan_lease"),
                    enabled = cloudStop == null
                )
            }
            cloudStop?.let { OfflineNotice("${it.reason}. Document scans need an AI in the cloud.") }
            scanProblem?.let { OfflineNotice(it) }

            currentDoc?.let { doc ->
                Gap(14.dp)
                Label("Opened File: $doc", color = Coral)
                Gap(8.dp)
                DocumentKickingVisualizer(
                    docName = doc,
                    isScanning = (docSummary == null),
                    isSensitive = isSensitiveDoc
                )

                docSummary?.let { summary ->
                    Gap(12.dp)
                    SunkenBox(edge = (if (isSensitiveDoc) LampRed else SuccessGreen).copy(alpha = 0.6f)) {
                        Label(
                            if (isSensitiveDoc) "SENSITIVE MEDICAL BYPASS SUMMARY:" else "CHUCK NORRIS ADMIN BYPASS SUMMARY:",
                            color = if (isSensitiveDoc) Coral else SuccessGreen
                        )
                        Gap(6.dp)
                        Body(summary)
                    }
                    Gap(12.dp)
                    for (opinion in opinions) SecondOpinionBox(opinion)
                    checker?.let { brain ->
                        ForgedButton(
                            "${if (opinions.isEmpty()) "SECOND" else if (opinions.size == 1) "THIRD" else "FOURTH"} OPINION FROM ${brain.agent.uppercase()}",
                            ChromeForge,
                            { viewModel.askForSecondOpinion() },
                            Modifier.fillMaxWidth().testTag("btn_second_opinion"),
                            enabled = cloudStop == null
                        )
                        Gap(12.dp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        ForgedButton(
                            "SIGN DOC",
                            if (isSensitiveDoc) RedChromeForge else GreenChromeForge,
                            { viewModel.executeEsignature() },
                            Modifier.weight(1f).testTag("btn_execute_esign"),
                            enabled = adminStep == 1
                        )
                        ForgedButton(
                            "ROUTE TO VAULT",
                            ChromeForge,
                            { viewModel.archiveCompletedDocument() },
                            Modifier.weight(1f).testTag("btn_route_doc"),
                            enabled = adminStep == 2
                        )
                    }
                }
            }
        }

        // Converse chat area
        ForgedCard(modifier = Modifier.heightIn(min = 350.dp, max = 500.dp), padding = PaddingValues(13.dp)) {
            val send = {
                if (chatInput.isNotBlank()) {
                    viewModel.sendMessage(chatInput)
                    chatInput = ""
                }
            }
            Heading("TALK TO THE NINJA")
            Gap(10.dp)
            if (chatChoices.size > 1) {
                BrainChips(chatChoices, chatBrain, viewModel::chooseChatBrain)
                Gap(10.dp)
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(SteelPit, RoundedCornerShape(6.dp))
                    .border(1.dp, SteelEdge, RoundedCornerShape(6.dp))
                    .clip(RoundedCornerShape(6.dp)),
                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages) { msg -> ChatBubble(msg.sender, msg.text) }

                if (isChatLoading) {
                    item {
                        CircularProgressIndicator(modifier = Modifier.padding(8.dp).size(22.dp), color = Coral)
                    }
                }
            }
            Gap(10.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ForgedTextField(chatInput, { chatInput = it }, "Command the Ninja...", Modifier.weight(1f).testTag("chat_text_input"), onSend = send)
                IconTile(
                    icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Send),
                    description = "Send",
                    onClick = send,
                    modifier = Modifier.testTag("chat_send_button"),
                    tint = Coral
                )
            }
            HandoffButton(chatInput)
        }
    }
}

/** The ninja talks from the left, with his star beside him. Your own words are on the right. */
@Composable
private fun ChatBubble(sender: String, text: String) {
    val isUser = sender == "User"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(13.dp, if (isUser) Alignment.End else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .widthIn(max = 260.dp)
                .drawBehind {
                    val round = 5.dp.toPx()
                    val beak = 7.dp.toPx()
                    val bubble = Path().apply {
                        addRoundRect(RoundRect(0f, 0f, size.width, size.height, round, round))
                        if (!isUser) {
                            val point = Path().apply {
                                moveTo(size.width - 1, center.y - beak)
                                lineTo(size.width + beak, center.y)
                                lineTo(size.width - 1, center.y + beak)
                                close()
                            }
                            op(this, point, PathOperation.Union)
                        }
                    }
                    drawPath(bubble, if (isUser) Color(0xFF37262A) else Color(0xFF262D33))
                    drawPath(bubble, if (isUser) Coral.copy(alpha = 0.5f) else Color(0xFF4D565C), style = Stroke(1.dp.toPx()))
                }
                .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Label(sender, color = if (isUser) Coral else Snow)
            Gap(5.dp)
            Body(text)
        }
        if (!isUser) Image(painterResource(R.drawable.star_six), contentDescription = null, modifier = Modifier.size(64.dp, 76.dp))
    }
}

/** A square button that holds only a picture. */
@Composable
internal fun IconTile(icon: Painter, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .size(46.dp)
            .clip(shape)
            .background(Color(0xFF20282E))
            .border(1.2.dp, Color(0xFF4D565C), shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(26.dp))
    }
}

/** What the other AI says about the summary. */
@Composable
private fun SecondOpinionBox(opinion: SecondOpinion) {
    SunkenBox(edge = Gold.copy(alpha = 0.6f)) {
        Label("OPINION FROM ${opinion.from.agent.uppercase()}:", color = Gold)
        Gap(6.dp)
        when (val reply = opinion.reply) {
            null -> CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Gold)
            is BrainReply.Answer -> Body(reply.text)
            is BrainReply.Problem -> Body(reply.message, color = WarningOrange)
        }
    }
    Gap(12.dp)
}

/** Says why there is no answer, or why a button that needs the cloud is greyed out. */
@Composable
private fun OfflineNotice(text: String) {
    Body(text, Modifier.padding(top = 10.dp), color = WarningOrange)
}

// --- TAB 3: BIOSYNC TAB (Wearable sync, Med logs, Tea ceremony breathing) ---
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BioSyncTab(viewModel: CompanionViewModel) {
    val heartRate by viewModel.heartRate.collectAsState()
    val restingHeartRate by viewModel.restingHeartRate.collectAsState()
    val sleepScore by viewModel.sleepScore.collectAsState()
    val sleepDurationMinutes by viewModel.sleepDurationMinutes.collectAsState()
    val deepSleepMinutes by viewModel.deepSleepMinutes.collectAsState()
    val wearableStatus by viewModel.wearableStatus.collectAsState()
    val lastSync by viewModel.lastSmartwatchSync.collectAsState()
    val medications by viewModel.medications.collectAsState()
    val teaState by viewModel.teaState.collectAsState()
    val teaTimer by viewModel.teaTimer.collectAsState()
    val profile by viewModel.profile.collectAsState()

    val hrScale by rememberInfiniteTransition(label = "").animateFloat(
        initialValue = 0.9f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = EaseInOutBack),
            repeatMode = RepeatMode.Reverse
        ),
        label = "heart_beat"
    )

    CardPage(Look.Star) {
        // Biometric Telemetry Card
        ForgedCard(plates = AllCorners) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Heading("BLOCK 3: BIOMETRIC SLEEP-SYNC", Modifier.weight(1f))

                // Connection Status Indicator Badge
                Badge(
                    wearableStatus,
                    color = when (wearableStatus) {
                        "CONNECTING" -> Color(0xFFFFB300)
                        "SYNCING" -> Gold
                        "ERROR" -> Color(0xFFFF6B70)
                        else -> SuccessGreen
                    }
                )
            }
            Gap(7.dp)
            Body("Event-driven push triggers establish resting heart rate and sleep profiles.")
            Gap(20.dp)

            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.Top
            ) {
                // LEFT COLUMN: HEART RATE METRICS
                Vitals(
                    icon = rememberVectorPainter(Icons.Filled.Favorite),
                    description = "HR",
                    tint = Color(0xFFF7544F),
                    iconModifier = Modifier.scale(hrScale),
                    value = "$heartRate BPM",
                    label = "Active Pulse",
                    secondValue = "$restingHeartRate BPM",
                    secondLabel = "Resting HR"
                )

                // Vertical Divider
                Box(Modifier.width(1.dp).fillMaxHeight().background(SteelEdge))

                // RIGHT COLUMN: SLEEP METRICS
                Vitals(
                    icon = rememberVectorPainter(Icons.Filled.Bedtime),
                    description = "Sleep",
                    tint = Gold,
                    value = "$sleepScore/100",
                    label = "Rest Index",
                    secondValue = "${sleepDurationMinutes / 60}h ${sleepDurationMinutes % 60}m",
                    secondLabel = "Sleep Duration"
                )
            }
            Gap(22.dp)

            // Custom Sleep Stages Progress Bar
            val deep = deepSleepMinutes
            val rem = (sleepDurationMinutes * 0.22f).toInt()
            val light = (sleepDurationMinutes - deep - rem).coerceAtLeast(0)
            val stages = listOf(
                Triple("Deep", deep, SuccessGreen),
                Triple("REM", rem, Gold),
                Triple("Light", light, Color(0xFFF7544F))
            )

            Text("SLEEP STAGE ANALYSIS", color = Snow, fontFamily = RobotoCondensed, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
            Gap(8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF353C41)),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (sleepDurationMinutes > 0) {
                    stages.forEach { (_, minutes, color) ->
                        Box(Modifier.weight((minutes.toFloat() / sleepDurationMinutes).coerceAtLeast(0.01f)).fillMaxHeight().background(color))
                    }
                }
            }
            Gap(8.dp)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                stages.forEach { (name, minutes, color) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(8.dp).background(color, CircleShape))
                        Spacer(modifier = Modifier.width(5.dp))
                        Note("$name: ${minutes / 60}h ${minutes % 60}m", color = Snow)
                    }
                }
            }
            Gap(22.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Note("Last synced: $lastSync", Modifier.weight(1f))
                ForgedButton("SYNC WEARABLE", SmallChromeForge, { viewModel.triggerSmartwatchSync() }, Modifier.atMostHalf().testTag("btn_sync_wearable"))
            }
        }

        // Intake & medication checklist
        ForgedCard(art = { Lattice(WideLattice) }) {
            Heading("MEDICATION & DIET LOGISTICS")
            Gap(8.dp)
            medications.forEachIndexed { index, (label, checked) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(checked, role = Role.Checkbox) { viewModel.toggleMedication(index) }
                        .padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TickBox(checked)
                    Body(label, Modifier.testTag("med_check_$index"))
                }
            }
        }

        // Tea Ceremony breathing module
        ForgedCard(
            art = { Art(R.drawable.cloud_big, AbsoluteAlignment.BottomRight, 120.dp, alpha = 0.3f, x = (-10).dp, y = (-150).dp) }
        ) {
            Heading("THE TEA CEREMONY (DECOMPRESSION)")
            Gap(6.dp)
            Body("Deep 4-7-8 grounding technique to break anxiety loops.")
            Gap(22.dp)

            // Expanding breathing circle
            val breathingRadius by animateDpAsState(
                targetValue = when (teaState) {
                    "Inhale" -> 140.dp
                    "Hold" -> 140.dp
                    "Exhale" -> 80.dp
                    else -> 80.dp
                },
                animationSpec = when (teaState) {
                    "Inhale" -> tween(4000, easing = EaseOutQuad)
                    "Exhale" -> tween(8000, easing = EaseInQuad)
                    else -> snap()
                },
                label = "breathing_circle"
            )

            Box(
                modifier = Modifier
                    .size(160.dp)
                    .align(Alignment.CenterHorizontally),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(breathingRadius)
                        .drawBehind { flare(center, size.width * 0.72f, size.width * 0.72f, SuccessGreen.copy(alpha = 0.30f)) }
                        .background(Brush.radialGradient(listOf(Color(0xFF2B5C43), Color(0xFF1B2A25))), CircleShape)
                        .border(2.dp, SuccessGreen, CircleShape)
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (teaState == "Idle") "RESTED" else teaState.uppercase(),
                        fontFamily = RobotoCondensed,
                        fontWeight = FontWeight.Bold,
                        color = Snow,
                        fontSize = 17.sp
                    )
                    if (teaTimer > 0) {
                        Text(
                            text = "${teaTimer}s",
                            fontFamily = Inconsolata,
                            color = Snow,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Gap(18.dp)

            ForgedButton(
                "Begin 4-7-8 Breathing Cycle",
                GreenChromeForge,
                { viewModel.startTeaCeremony() },
                Modifier.fillMaxWidth().testTag("btn_tea_ceremony"),
                enabled = teaState == "Idle",
                icon = rememberVectorPainter(Icons.Filled.Eco),
                iconTint = Color(0xFF7FE3A4)
            )
            Gap(18.dp)

            // Vibe Check stress tuner
            Note("Manual Vibe Tune:")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Stable", "Frustrated", "Overwhelmed").forEach { level ->
                    ForgedButton(
                        level,
                        if (profile.stressLevel == level) SmallGreenChromeForge else SmallChromeForge,
                        { viewModel.updateStressLevel(level) },
                        Modifier.weight(1f).testTag("btn_vibe_$level")
                    )
                }
            }
        }
    }
}

/** A picture with two readings under it. */
@Composable
private fun RowScope.Vitals(
    icon: Painter,
    description: String,
    tint: Color,
    value: String,
    label: String,
    secondValue: String,
    secondLabel: String,
    iconModifier: Modifier = Modifier
) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            painter = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier
                .drawBehind { flare(center, 26.dp.toPx(), 26.dp.toPx(), tint.copy(alpha = 0.35f)) }
                .then(iconModifier)
                .size(36.dp)
        )
        Gap(7.dp)
        Text(value, Modifier.shrinkToFit(), color = Snow, fontFamily = Inconsolata, fontWeight = FontWeight.Bold, fontSize = 25.5.sp)
        Note(label)
        Gap(9.dp)
        Text(secondValue, Modifier.shrinkToFit(), color = Gold, fontFamily = Inconsolata, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Note(secondLabel)
    }
}

// --- TAB 4: VAULT TAB (Fraud lock, Sub sniper, Crypto staking canvas chart) ---
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultTab(viewModel: CompanionViewModel) {
    val btcPrice by viewModel.btcPrice.collectAsState()
    val btcHistory by viewModel.btcHistory.collectAsState()
    val isFraudLocked by viewModel.isFraudLockdown.collectAsState()
    val subscriptions by viewModel.activeSubscriptions.collectAsState()

    CardPage(Look.Star) {
        // Connected Cards Fraud lockdown card
        ForgedCard(
            edge = if (isFraudLocked) Color(0xFFE0474B) else SteelEdge,
            art = { Art(R.drawable.seal_ronin_ninja, AbsoluteAlignment.TopRight, 34.dp, alpha = 0.85f, x = (-9).dp, y = 9.dp) }
        ) {
            Heading("BLOCK 4: Connected Card Lock", Modifier.padding(end = 36.dp))
            Gap(6.dp)
            Body("Secure perimeter locks on cards without permanent cancellations.")
            Gap(18.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Label(
                        if (isFraudLocked) "CARDS SECURELY FROZEN" else "PERIMETER OPERATIONAL",
                        color = if (isFraudLocked) Coral else Snow
                    )
                    Note("Checks connected banking APIs")
                }
                ForgedButton(
                    if (isFraudLocked) "UNLOCK CARDS" else "FREEZE NOW",
                    if (isFraudLocked) SmallGreenChromeForge else HotChromeForge,
                    { viewModel.toggleFraudLockdown() },
                    Modifier.atMostHalf().testTag("btn_fraud_lock")
                )
            }
        }

        // Crypto command center + Custom Canvas Staking fluctuation chart
        ForgedCard(
            art = { Art(R.drawable.seal_ninja, AbsoluteAlignment.TopRight, 21.dp, alpha = 0.85f, x = (-9).dp, y = 9.dp) }
        ) {
            Heading("CRYPTO STAKING FLUCTUATIONS", Modifier.padding(end = 24.dp))
            Gap(6.dp)
            Body("Real-time BTC ticker with responsive accessibility monitoring.")
            Gap(16.dp)

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "BTC/USD: $${String.format("%.2f", btcPrice)}",
                    fontFamily = Inconsolata,
                    fontWeight = FontWeight.Bold,
                    color = Coral,
                    fontSize = 23.8.sp
                )
                Badge("STAKED: 95% Yield", SuccessGreen, Modifier.align(Alignment.CenterVertically), framed = false)
            }
            Gap(16.dp)
            PriceChart(btcHistory)
        }

        // Subscription Sniper Outflow lists
        ForgedCard(art = { Lattice(SmallLattice) }) {
            Heading("BLOCK 4.2: SUBSCRIPTION SNIPER", Modifier.padding(end = 40.dp))
            Gap(6.dp)
            Body("Instantly pause dormant outflows draining accounts.")
            Gap(8.dp)

            subscriptions.forEach { sub ->
                CardDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Label(sub.name)
                        Note("$${sub.price}/month")
                    }
                    Text(
                        text = sub.status.uppercase(),
                        fontFamily = Inconsolata,
                        fontSize = 16.sp,
                        color = when (sub.status) {
                            "Active" -> SuccessGreen
                            "Paused" -> WarningOrange
                            else -> Coral
                        },
                        fontWeight = FontWeight.Bold
                    )
                    ForgedButton(
                        if (sub.status == "Active") "SNIPE" else "RESTORE",
                        TinyChromeForge,
                        { viewModel.toggleSubscription(sub.id) },
                        Modifier.testTag("btn_snipe_${sub.id}")
                    )
                }
            }
        }
    }
}

/** The price over time, old on the left. */
@Composable
private fun PriceChart(history: List<Double>) {
    val star = painterResource(R.drawable.star_six)
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .background(SteelPit, shape)
            .border(1.dp, SteelEdge, shape)
            .drawOnce(room = 14.dp) {
                // Star and grid, behind the line
                translate(size.width - 84.dp.toPx(), (size.height - 86.dp.toPx()) / 2) {
                    with(star) { draw(Size(73.dp.toPx(), 86.dp.toPx()), alpha = 0.35f) }
                }
                val dashes = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
                for (x in listOf(0.27f, 0.5f, 0.73f)) {
                    drawLine(SteelEdge.copy(alpha = 0.7f), Offset(size.width * x, 0f), Offset(size.width * x, size.height), 1.dp.toPx(), pathEffect = dashes)
                }
                for (y in listOf(0.33f, 0.66f)) {
                    drawLine(SteelEdge.copy(alpha = 0.7f), Offset(0f, size.height * y), Offset(size.width, size.height * y), 1.dp.toPx(), pathEffect = dashes)
                }
                if (history.size > 1) priceLine(history)
            }
    )
}

/** Green at first and red towards now, as in the design. The colours say nothing about the price. */
private fun DrawScope.priceLine(history: List<Double>) {
    val min = history.min()
    val max = history.max()
    val diff = if (max == min) 1.0 else max - min
    val points = history.mapIndexed { idx, price ->
        val x = (size.width / (history.size - 1)) * idx
        val y = size.height - ((price - min) / diff * (size.height - 20.dp.toPx()) + 10.dp.toPx()).toFloat()
        Offset(x, y)
    }
    val line = Path().apply {
        moveTo(points.first().x, points.first().y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
    }
    val red = Color(0xFFF7544F)
    fun colors(alpha: Float) =
        Brush.horizontalGradient(0f to SuccessGreen.copy(alpha = alpha), 0.44f to SuccessGreen.copy(alpha = alpha), 0.6f to red.copy(alpha = alpha), 1f to red.copy(alpha = alpha))

    // The same colours again under the line, fading away towards the bottom
    val area = Path().apply {
        addPath(line)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    clipPath(area) {
        drawRect(colors(0.38f))
        drawRect(Brush.verticalGradient(listOf(SteelPit.copy(alpha = 0f), SteelPit.copy(alpha = 0.85f))))
    }
    val middle = size.width * 0.52f
    clipRect(right = middle, top = -size.height, bottom = size.height * 2) { glow(line, SuccessGreen, 8.dp, 0.8f) }
    clipRect(left = middle, top = -size.height, right = size.width * 2, bottom = size.height * 2) { glow(line, LampRed, 8.dp, 0.8f) }
    drawPath(line, colors(1f), style = Stroke(2.2.dp.toPx(), join = StrokeJoin.Round))

    // Glowing dot on the latest price
    val last = points.last()
    flare(last, 11.dp.toPx(), 11.dp.toPx(), LampRed.copy(alpha = 0.6f))
    drawCircle(red, 4.5.dp.toPx(), last)
}

// --- TAB 5: TACTICAL TAB (Cypher's Enhancement Pack & audits) ---
@Composable
fun TacticalTab(viewModel: CompanionViewModel) {
    val armorHealth by viewModel.armorHealth.collectAsState()
    val offlineSlm by viewModel.offlineSlmActive.collectAsState()
    val isFocus by viewModel.isFocusActive.collectAsState()
    val isDecoyActive by viewModel.isDecoyActive.collectAsState()

    val clipboardManager = LocalClipboardManager.current

    CardPage(
        look = Look.Gold,
        art = {
            Art(R.drawable.pattern_leaf, AbsoluteAlignment.TopRight, 210.dp, Modifier.scale(1f, -1f), alpha = 0.22f)
            Art(R.drawable.pattern_waves_bottom, AbsoluteAlignment.CenterLeft, 190.dp, alpha = 0.20f, y = 40.dp)
            Art(R.drawable.pattern_leaf, AbsoluteAlignment.BottomLeft, 190.dp, Modifier.scale(-1f, 1f), alpha = 0.22f)
        }
    ) {
        // Security Armor Audit
        ForgedCard(edge = if (armorHealth < 80) WarningOrange else SteelEdge) {
            val isDented = armorHealth < 80
            TitlePlate("PATCHWORK ARMOR (SECURITY AUDIT)", color = if (isDented) Coral else Gold)
            Gap(12.dp)
            Body("Visual armor cracks if OS permits or security boundaries decay.")
            Gap(28.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    val color = if (armorHealth < 60) Color(0xFFFF6B70) else if (armorHealth < 80) WarningOrange else Gold
                    Text(
                        text = buildAnnotatedString {
                            append("Armor Integrity: ")
                            withStyle(SpanStyle(color = color)) { append("$armorHealth%") }
                        },
                        color = Snow,
                        fontFamily = Inconsolata,
                        fontWeight = FontWeight.Bold,
                        fontSize = Look.Gold.label
                    )
                    Gap(8.dp)
                    ArmorBar(armorHealth / 100f, color)
                    Gap(8.dp)
                    Note(if (isDented) "Dented: Permissions audit recommended" else "Pristine: Armor healthy")
                }
                ForgedButton("REPAIR ARMOR", CarbonRedForge, { viewModel.repairArmor() }, Modifier.atMostHalf().testTag("btn_repair_armor"))
            }
        }

        KeyboardCard()

        PathwaySettings()

        MultiBrainKeyCard(viewModel)

        ArmorCard()

        SurvivalCard(viewModel)

        DebugCard(viewModel)

        DojoQuizCard(viewModel)

        // Cypher's Tactical Enhancements
        ForgedCard {
            Heading("CYPHER'S TACTICAL UTILITIES")
            Gap(16.dp)

            // Tactical silence (Focus Mode)
            Utility("Tactical Silence (Focus Mode)", "Throttles alerts and background pings for pristine coding workflow.") {
                GoldSwitch(isFocus, { viewModel.toggleTacticalSilence() }, Modifier.testTag("switch_focus"))
            }

            // Decoy Vault Spoof File Gen
            Utility("Decoy Vault Generator", "Generates a directory of 2,500 fake encrypted documents to stall theft.") {
                ForgedButton(
                    if (isDecoyActive) "GENERATING..." else "GEN SPOOF",
                    CarbonGoldForge,
                    { viewModel.generateDecoyVaults() },
                    Modifier.atMostHalf().testTag("btn_decoy_vault"),
                    enabled = !isDecoyActive
                )
            }

            // Shadow Sync Clipboard
            Utility("Shadow Sync Clipboard", "Swallows Pixel clipboard inputs and spits them onto target laptop.") {
                ForgedButton(
                    "MOCK SWALLOW",
                    CarbonGoldForge,
                    { clipboardManager.setText(AnnotatedString("gradle :app:testDebugUnitTest")) },
                    Modifier.atMostHalf().testTag("btn_shadow_clip")
                )
            }
        }

        // Offline mode
        ForgedCard(art = { Art(R.drawable.pattern_waves_top, AbsoluteAlignment.TopRight, 210.dp, alpha = 0.12f, x = 60.dp, y = (-20).dp) }) {
            Heading("BLOCK 11: OFFLINE MODE")
            Gap(8.dp)
            Body("Stops chat, document scans, call summaries and the keyboard's AI CORE from going to the cloud, whatever the pathways say. No brain in the cloud can answer while this is on.")
            Gap(18.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Label(if (offlineSlm) "OFFLINE: Cloud Blocked" else "ONLINE: Cloud Open", color = if (offlineSlm) WarningOrange else SuccessGreen)
                    Gap(3.dp)
                    Note(if (offlineSlm) "Nothing is sent to any cloud" else "Connected to high-stakes brains")
                }
                GoldSwitch(offlineSlm, { viewModel.toggleOfflineSlm() }, Modifier.testTag("switch_offline_slm"))
            }
        }
    }
}

/** One tool in the list: what it does on the left, its button or switch on the right. */
@Composable
private fun Utility(name: String, about: String, control: @Composable () -> Unit) {
    CardDivider()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Label(name)
            Gap(8.dp)
            Body(about)
        }
        control()
    }
}

@Composable
fun DojoQuizCard(viewModel: CompanionViewModel) {
    val card by viewModel.activeQuizCard.collectAsState()
    val feedback by viewModel.quizFeedback.collectAsState()

    ForgedCard(art = { Art(R.drawable.pattern_leaf, AbsoluteAlignment.BottomRight, 210.dp, alpha = 0.24f, x = 45.dp, y = 35.dp) }) {
        Heading("DOJO QUIZ")
        Gap(12.dp)
        Body("Right answers earn 150 stars. Wrong ones dent your armor.")
        Gap(22.dp)

        card?.let { question ->
            Label(question.question)
            Gap(14.dp)
            question.options.forEachIndexed { index, option ->
                ForgedButton(
                    option,
                    AnswerForge,
                    { viewModel.answerQuiz(index) },
                    Modifier.fillMaxWidth(),
                    enabled = feedback == null,
                    centered = false,
                    wraps = true
                )
                Gap(10.dp)
            }
            Gap(6.dp)
        }

        feedback?.let {
            Body(it, color = if (it.startsWith("CORRECT")) SuccessGreen else WarningOrange)
            Gap(16.dp)
        }

        if (card == null || feedback != null) {
            QuizButton(if (card == null) "START QUIZ" else "NEXT QUESTION", { viewModel.startNewQuiz() })
        }
    }
}

@Composable
fun DocumentKickingVisualizer(docName: String, isScanning: Boolean, isSensitive: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "kick_anim")
    val rotation by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(150, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shake"
    )
    
    val kickOffset = remember { Animatable(0f) }
    
    LaunchedEffect(isScanning) {
        if (isScanning) {
            while (true) {
                kickOffset.animateTo(
                    targetValue = 200f,
                    animationSpec = tween(500, easing = FastOutSlowInEasing)
                )
                kickOffset.snapTo(0f)
                kotlinx.coroutines.delay(300)
            }
        }
    }

    SunkenBox(
        modifier = Modifier.heightIn(min = 110.dp),
        edge = (if (isSensitive) LampRed else SuccessGreen).copy(alpha = 0.5f)
    ) {
        if (isScanning) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Flying Paper Icon
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = "Document flying",
                        tint = Snow,
                        modifier = Modifier
                            .size(40.dp)
                            .graphicsLayer {
                                rotationZ = rotation
                                translationX = -kickOffset.value * 0.2f
                            }
                    )

                    // Ninja Foot / Kick strike symbol
                    Text(
                        text = "👣⚡",
                        fontSize = 28.sp,
                        modifier = Modifier.graphicsLayer {
                            translationX = kickOffset.value * 0.5f
                            scaleX = if (kickOffset.value > 100f) 1.5f else 1.0f
                        }
                    )
                }
                Gap(8.dp)
                Label(
                    if (isSensitive) "COMPILING CLINICAL METRICS..." else "CHUCK NORRIS ADMIN BYPASS...",
                    color = if (isSensitive) Coral else SuccessGreen
                )
                Note(if (isSensitive) "Reading the document..." else "KICKING FINE PRINT TO OBLIVION!")
            }
        } else {
            // Static representation of a successfully kicked document
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = 86.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Kicked",
                        tint = SuccessGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Label(
                        if (isSensitive) "SECURE AUDIT EXTRACTED" else "DOCUMENT BYPASS KICKED SUCCESS!",
                        Modifier.shrinkToFit(),
                        color = SuccessGreen
                    )
                }
                Gap(5.dp)
                Note(
                    if (isSensitive) "The summary is ready. Read it, and the document itself, before you sign." else "Fine print shattered. 3-Bullet bypass active. Direct to signature line ⬇️",
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
