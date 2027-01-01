package com.example.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.NinjaOverlayService
import com.example.R
import com.example.data.CompanionAction
import com.example.data.CompanionProfile
import com.example.data.SlangTerm
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompanionApp(
    viewModel: CompanionViewModel = viewModel()
) {
    val profile by viewModel.profile.collectAsState()
    val actions by viewModel.allActions.collectAsState()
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
    var showCinematicSequence by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        // 1. Draw deep black background
                        drawRect(color = CarbonBlack)
                        
                        // 2. Draw glowing orange radial gradient at top right
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0x1CF97316), Color.Transparent),
                                center = Offset(size.width * 0.85f, size.height * 0.15f),
                                radius = size.width * 0.8f
                            ),
                            center = Offset(size.width * 0.85f, size.height * 0.15f),
                            radius = size.width * 0.8f
                        )
                        
                        // 3. Draw glowing slate-blue radial gradient at bottom left
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0x0C94A3B8), Color.Transparent),
                                center = Offset(size.width * 0.15f, size.height * 0.85f),
                                radius = size.width * 0.7f
                            ),
                            center = Offset(size.width * 0.15f, size.height * 0.85f),
                            radius = size.width * 0.7f
                        )
                        
                        // 4. Draw frosted background grid patterns
                        val step = 44.dp.toPx()
                        for (x in 0..size.width.toInt() step step.toInt()) {
                            drawLine(
                                color = Color(0x05FFFFFF),
                                start = Offset(x.toFloat(), 0f),
                                end = Offset(x.toFloat(), size.height),
                                strokeWidth = 1f
                            )
                        }
                        for (y in 0..size.height.toInt() step step.toInt()) {
                            drawLine(
                                color = Color(0x05FFFFFF),
                                start = Offset(0f, y.toFloat()),
                                end = Offset(size.width, y.toFloat()),
                                strokeWidth = 1f
                            )
                        }
                    }
            ) {
                Scaffold(
                    topBar = {
                        CenterAlignedTopAppBar(
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LocalAtm,
                                        contentDescription = "Ninja Icon",
                                        tint = CyberCrimson,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "RONIN CO-PILOT",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = CyberCrimson
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { showEmergencyDialog = true },
                                    modifier = Modifier.testTag("emergency_trigger")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = "Emergency Menu",
                                        tint = CyberCrimson
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                containerColor = Color(0x12FFFFFF) // Frosted glass top app bar
                            )
                        )
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = Color(0x14FFFFFF), // Frosted glass navigation bar
                            tonalElevation = 0.dp
                        ) {
                        val navItems = listOf(
                            Triple("Dojo", Icons.Default.Home, Icons.Outlined.Home),
                            Triple("Ops", Icons.Default.Image, Icons.Outlined.Image),
                            Triple("BioSync", Icons.Default.Favorite, Icons.Outlined.Favorite),
                            Triple("Vault", Icons.Default.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
                            Triple("Tactical", Icons.Default.Shield, Icons.Outlined.Shield)
                        )

                        navItems.forEachIndexed { index, (label, filledIcon, outlinedIcon) ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == index) filledIcon else outlinedIcon,
                                        contentDescription = label,
                                        tint = if (selectedTab == index) CyberCyan else MutedSlate
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = SlateGrey
                                )
                            )
                        }
                    }
                },
                containerColor = Color.Transparent
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CarbonBlack)
                        .padding(innerPadding)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ninja_bg),
                        contentDescription = "Background",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        alpha = 0.4f
                    )
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Top status indicators bar
                        StatusHeader(
                            profile = profile,
                            scavengerPoints = scavengerPoints,
                            isFocusActive = isFocusActive,
                            onScanEnvironment = { viewModel.spawnScavengerStars() }
                        )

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
                                3 -> VaultTab(viewModel = viewModel)
                                4 -> TacticalTab(viewModel = viewModel)
                            }
                        }
                    }

                    // Floating Scavenger stars drops
                    scavengerDrops.forEachIndexed { idx, (rx, ry) ->
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val px = rx * maxWidth.value
                            val py = ry * maxHeight.value
                            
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
                                    .absoluteOffset(x = px.dp, y = py.dp)
                                    .size(48.dp)
                                    .scale(starScale)
                                    .testTag("scavenger_star_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = "Scavenger Star",
                                    tint = WarningOrange,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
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

        // Cinematic 24fps Anime Sequence Overlay
        if (showCinematicSequence) {
            CinematicSequenceOverlay(
                onDismiss = { showCinematicSequence = false }
            )
        }

        // Emergency Dialog Menu
        if (showEmergencyDialog) {
            AlertDialog(
                onDismissRequest = { showEmergencyDialog = false },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(imageVector = Icons.Filled.Warning, contentDescription = "Code Red", tint = CyberCrimson)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "CRITICAL INTRUSION RESPONSE",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyberCrimson,
                            fontSize = 16.sp
                        )
                    }
                },
                text = {
                    Column {
                        Text(
                            "Execute standard defensive and self-destruct protocols instantly.",
                            color = OffWhite,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        
                        Button(
                            onClick = {
                                viewModel.triggerSmokeBomb()
                                showEmergencyDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SlateGrey, contentColor = OffWhite),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_smoke_bomb")
                        ) {
                            Icon(imageVector = Icons.Filled.Cloud, contentDescription = "Smoke", tint = CyberCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Deploy Smoke Bomb Screen", fontFamily = FontFamily.Monospace)
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))

                        Button(
                            onClick = {
                                viewModel.triggerEmpGrenade()
                                showEmergencyDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SlateGrey, contentColor = OffWhite),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_emp_grenade")
                        ) {
                            Icon(imageVector = Icons.Filled.FlashOn, contentDescription = "EMP", tint = WarningOrange)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("EMP Public Wi-Fi Lockdown", fontFamily = FontFamily.Monospace)
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Button(
                            onClick = {
                                showWipeConfirmDialog = true
                                showEmergencyDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CyberCrimson),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_code_red")
                        ) {
                            Icon(imageVector = Icons.Filled.DeleteForever, contentDescription = "Wipe", tint = Color.White)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("CODE RED (Shred memory registers)", fontFamily = FontFamily.Monospace, color = Color.White)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showEmergencyDialog = false }) {
                        Text("CANCEL", color = CyberCyan, fontFamily = FontFamily.Monospace)
                    }
                },
                containerColor = DialogGrey
            )
        }

        // Wipe Confirmation Dialog
        if (showWipeConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showWipeConfirmDialog = false },
                title = {
                    Text(
                        "PERMANENT CLEANSE?",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCrimson
                    )
                },
                text = {
                    Text(
                        "Are you sure? This will wipe the SQLite Room database logs, clear all learned slang, reset your progression, and execute a high-entropy shred of all temporary local caches. This cannot be undone.",
                        fontFamily = FontFamily.Monospace,
                        color = OffWhite,
                        fontSize = 12.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.executeEmergencyWipe()
                            showWipeConfirmDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyberCrimson)
                    ) {
                        Text("ERASE MEMORY", fontFamily = FontFamily.Monospace, color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showWipeConfirmDialog = false }) {
                        Text("CANCEL", color = CyberCyan, fontFamily = FontFamily.Monospace)
                    }
                },
                containerColor = DialogGrey
            )
        }

        // Add Slang Dialog
        if (showAddSlangDialog) {
            var term by remember { mutableStateOf("") }
            var definition by remember { mutableStateOf("") }

            AlertDialog(
                onDismissRequest = { showAddSlangDialog = false },
                title = {
                    Text(
                        "TEACH NINJA SLANG",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan
                    )
                },
                text = {
                    Column {
                        OutlinedTextField(
                            value = term,
                            onValueChange = { term = it },
                            label = { Text("Custom Slang Phrase", fontFamily = FontFamily.Monospace) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyberCyan,
                                focusedLabelColor = CyberCyan,
                                cursorColor = CyberCyan
                            ),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_slang_term")
                        )
                    
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = definition,
                            onValueChange = { definition = it },
                            label = { Text("Definition / Meaning", fontFamily = FontFamily.Monospace) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyberCyan,
                                focusedLabelColor = CyberCyan,
                                cursorColor = CyberCyan
                            ),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_slang_def")
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (term.isNotBlank() && definition.isNotBlank()) {
                                viewModel.addCustomSlang(term, definition)
                                showAddSlangDialog = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CyberCyan)
                    ) {
                        Text("SYNC SLANG", color = CarbonBlack, fontFamily = FontFamily.Monospace)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAddSlangDialog = false }) {
                        Text("CANCEL", color = CyberCyan, fontFamily = FontFamily.Monospace)
                    }
                },
                containerColor = DialogGrey
            )
        }
    }
}

@Composable
fun StatusHeader(
    profile: CompanionProfile,
    scavengerPoints: Int,
    isFocusActive: Boolean,
    onScanEnvironment: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SlateGrey)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isFocusActive) CyberCrimson else SuccessGreen)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isFocusActive) "FOCUS: ACTIVE" else "MODE: MONITORING",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isFocusActive) CyberCrimson else SuccessGreen
                )
            }
            Text(
                text = "Stars: ${profile.totalStars} | Rank: Level ${(profile.totalStars / 1000) + 1}",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = OffWhite.copy(alpha = 0.7f)
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Scavenge: $scavengerPoints",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = CyberCyan,
                modifier = Modifier.padding(end = 8.dp)
            )
            IconButton(
                onClick = onScanEnvironment,
                modifier = Modifier
                    .size(32.dp)
                    .background(Color(0x10FF9100), CircleShape)
                    .testTag("scan_star_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Scan",
                    tint = WarningOrange,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

// --- DUMMY OVERLAY SCREENS FOR ACTIONS ---
@Composable
fun DummySmokeScreen(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CarbonBlack)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Cloud,
                contentDescription = "Smoke Bomb",
                tint = MutedSlate,
                modifier = Modifier.size(120.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                "SMOKE BOMB ACTIVE",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = CyberCyan
            )
                    
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "Financial records and sensitive tabs have been hidden automatically in background vaults. Standard weather screen fallback initialized.",
                color = OffWhite,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(32.dp))
            CircularProgressIndicator(color = CyberCyan)
        }
    }
}

@Composable
fun ScrollWidget(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(55.dp)
            .height(85.dp)
            .background(Color(0xFFD6C2AC), RoundedCornerShape(4.dp))
            .border(1.5.dp, Color(0xFF2B1F13), RoundedCornerShape(4.dp))
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        // Draw wooden roller handles at top and bottom
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.9f)
                .height(3.dp)
                .background(Color(0xFF1F140A))
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.9f)
                .height(3.dp)
                .background(Color(0xFF1F140A))
        )
        
        // Vertical Kanji Text
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            text.forEach { char ->
                Text(
                    text = char.toString(),
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color(0xFF1F140A)
                )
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

    Button(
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
        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = WarningOrange),
        border = BorderStroke(1.dp, WarningOrange),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            if (isOnScreen) "STOP NINJA OVERLAY" else "ACTIVATE NINJA OVERLAY",
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp
        )
    }
    Text(
        "Floats over your other apps and makes noise.",
        fontFamily = FontFamily.Monospace,
        color = MutedSlate,
        fontSize = 10.sp,
        textAlign = TextAlign.Center
    )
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
    val quizCard by viewModel.activeQuizCard.collectAsState()
    val quizFeedback by viewModel.quizFeedback.collectAsState()
    val armorHealth by viewModel.armorHealth.collectAsState()
    val isMaskEquipped by viewModel.isMaskEquipped.collectAsState()
    val isSashEquipped by viewModel.isSashEquipped.collectAsState()
    val bodilyNoisesEnabled by viewModel.bodilyNoisesEnabled.collectAsState()
    val gibberishEnabled by viewModel.gibberishEnabled.collectAsState()
    val bodilyNoiseFrequency by viewModel.bodilyNoiseFrequency.collectAsState()
    val gibberishFrequency by viewModel.gibberishFrequency.collectAsState()
    val beatboxFrequency by viewModel.beatboxFrequency.collectAsState()
    val musicalInterludeFrequency by viewModel.musicalInterludeFrequency.collectAsState()
    val nostalgiaEnabled by viewModel.nostalgiaEnabled.collectAsState()
    val nostalgiaFrequency by viewModel.nostalgiaFrequency.collectAsState()
    val naughtyModeEnabled by viewModel.naughtyModeEnabled.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            // Dojo Avatar and adaptive gear
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateGrey),
                border = BorderStroke(1.dp, Color(0x20F97316)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "THE CHRONO-DOJO",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan,
                        fontSize = 14.sp
                    )
                    
                    Spacer(modifier = Modifier.height(12.dp))

                    // Avatar and visual ornaments container
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        // 1. Large background Kanji letters for deep decorative styling
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("鋼", fontSize = 42.sp, color = Color(0x12FFFFFF), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                                Text("鈴", fontSize = 42.sp, color = Color(0x12FFFFFF), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                                Text("鐵", fontSize = 42.sp, color = Color(0x12FFFFFF), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("忍", fontSize = 42.sp, color = Color(0x12FFFFFF), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                                Text("影", fontSize = 42.sp, color = Color(0x12FFFFFF), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                                Text("術", fontSize = 42.sp, color = Color(0x12FFFFFF), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)
                            }
                        }

                        // 2. Custom tilted scroll widgets
                        ScrollWidget(
                            text = "密字",
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 8.dp)
                                .graphicsLayer {
                                    rotationZ = -18f
                                    translationY = -25f
                                }
                        )

                        ScrollWidget(
                            text = "忍影",
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp)
                                .graphicsLayer {
                                    rotationZ = 15f
                                    translationY = -15f
                                }
                        )

                        ScrollWidget(
                            text = "鈍隈",
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 8.dp, bottom = 12.dp)
                                .graphicsLayer {
                                    rotationZ = -12f
                                    translationY = 5f
                                }
                        )

                        ScrollWidget(
                            text = "無穏",
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 8.dp, bottom = 12.dp)
                                .graphicsLayer {
                                    rotationZ = 18f
                                    translationY = 10f
                                }
                        )

                        // 3. Flowing Red Sash/Scarf Ribbon (Vector Path)
                        if (isSashEquipped) {
                            Canvas(
                                modifier = Modifier
                                    .size(160.dp)
                                    .graphicsLayer {
                                        translationX = 40f
                                        translationY = 15f
                                    }
                            ) {
                                val path = Path().apply {
                                    moveTo(size.width * 0.45f, size.height * 0.5f)
                                    quadraticBezierTo(
                                        size.width * 0.65f, size.height * 0.42f,
                                        size.width * 0.85f, size.height * 0.53f
                                    )
                                    quadraticBezierTo(
                                        size.width * 0.98f, size.height * 0.62f,
                                        size.width * 1.25f, size.height * 0.42f
                                    )
                                    lineTo(size.width * 1.25f, size.height * 0.52f)
                                    quadraticBezierTo(
                                        size.width * 0.98f, size.height * 0.72f,
                                        size.width * 0.85f, size.height * 0.63f
                                    )
                                    quadraticBezierTo(
                                        size.width * 0.65f, size.height * 0.52f,
                                        size.width * 0.45f, size.height * 0.62f
                                    )
                                    close()
                                }
                                drawPath(path = path, color = Color(0xFFDC2626)) // Bright Crimson Red Sash
                            }
                        }

                        // 4. Central Avatar Circle with Golden/Orange Aura Ring
                        Box(
                            modifier = Modifier.size(130.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            // Radial gradient glowing background aura
                            Box(
                                modifier = Modifier
                                    .size(125.dp)
                                    .background(
                                        brush = Brush.radialGradient(
                                            colors = listOf(Color(0xFFFF9100).copy(alpha = 0.35f), Color.Transparent)
                                        ),
                                        shape = CircleShape
                                    )
                            )
                            
                            // Image Avatar
                            Box(
                                modifier = Modifier
                                    .size(105.dp)
                                    .clip(CircleShape)
                                    .background(CarbonBlack)
                                    .border(
                                        width = 2.dp,
                                        color = if (isSick) WarningOrange else CyberCyan,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ninja_avatar),
                                    contentDescription = "Ninja Chronos Avatar",
                                    modifier = Modifier.fillMaxSize()
                                )
                                
                                if (profile.boundaryUntil > System.currentTimeMillis()) {
                                    // "Kick rocks" visual boundary shield overlay
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.75f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "BOUNDS",
                                            color = CyberCrimson,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Ninja Chronos (Age ${profile.age})",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = OffWhite,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "Current Outfit: Active Encrypted Gi\n${if (isSashEquipped) "+ Red Sash " else ""}(Mask ${if (isMaskEquipped) "ON" else "OFF"})",
                        fontFamily = FontFamily.Monospace,
                        color = MutedSlate,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Boundary Status Card if "Kick rocks" was run
                    if (profile.boundaryUntil > System.currentTimeMillis()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CarbonBlack),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "KICKED ROCKS BOUNDARY ACTIVE",
                                    color = CyberCrimson,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                                Text(
                                    "Ninja is currently meditating in deep space. Click below to recall.",
                                    color = OffWhite,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                                Button(
                                    onClick = { viewModel.clearBoundaryRetreat() },
                                    colors = ButtonDefaults.buttonColors(containerColor = SlateGrey)
                                ) {
                                    Text("RECALL COMPANION", fontFamily = FontFamily.Monospace, color = CyberCyan)
                                }
                            }
                        }
                    }

                    
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onToggleSick,
                            colors = ButtonDefaults.buttonColors(containerColor = if (isSick) WarningOrange else CarbonBlack),
                            border = BorderStroke(1.dp, if (isSick) WarningOrange else MutedSlate),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (isSick) "SOLVE SICK DIAG" else "TEST CODE RED DIAG",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = if (isSick) CarbonBlack else OffWhite
                            )
                        }

                        Button(
                            onClick = onPlayCinematic,
                            colors = ButtonDefaults.buttonColors(containerColor = CyberCrimson),
                            border = BorderStroke(1.dp, CyberCyan),
                            modifier = Modifier.weight(1f).testTag("btn_play_cinematic_main")
                        ) {
                            Icon(imageVector = Icons.Filled.Movie, contentDescription = "Cinematic", modifier = Modifier.size(14.dp), tint = OffWhite)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "CINEMATIC 24FPS",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = OffWhite,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    NinjaOverlayButton()
                }
            }
        }

        item {
            // Featured Anime Cinematic Sequence Module
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateGrey),
                border = BorderStroke(1.5.dp, CyberCrimson),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(imageVector = Icons.Filled.Movie, contentDescription = "Cutscene", tint = CyberCrimson, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "ANIME CINEMATIC SEQUENCE",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            fontSize = 13.sp
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "24fps Cel-Shaded Cyber-Ninja Sequence: Reboot -> Hardware Dump -> Blue Grid -> Smoke Evasion & Spinning Shuriken",
                        color = OffWhite.copy(alpha = 0.85f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = onPlayCinematic,
                        colors = ButtonDefaults.buttonColors(containerColor = CyberCrimson),
                        border = BorderStroke(1.dp, CyberCyan),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("btn_play_cinematic_card")
                    ) {
                        Icon(imageVector = Icons.Filled.PlayArrow, contentDescription = "Play Cutscene", tint = OffWhite)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "PLAY 24FPS CINEMATIC SEQUENCE",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = OffWhite
                        )
                    }
                }
            }
        }

        item {
            // Dojo Training Flashcards Module
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateGrey),
                border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "DOJO TRAINING ROOM",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan,
                        fontSize = 13.sp
                    )
                    Text(
                        "Quiz yourself on professional linux, git, and AI topics.",
                        color = MutedSlate,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "GEAR CONFIG",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.toggleMask() },
                            colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack),
                            border = BorderStroke(1.dp, Color(0x30FFFFFF)),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(imageVector = Icons.Default.VisibilityOff, contentDescription = "Mask", modifier = Modifier.size(16.dp), tint = MutedSlate)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isMaskEquipped) "REMOVE MASK" else "EQUIP MASK", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = MutedSlate)
                        }
                        Button(
                            onClick = { viewModel.toggleSash() },
                            colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack),
                            border = BorderStroke(1.dp, Color(0x30FFFFFF)),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Settings, contentDescription = "Sash", modifier = Modifier.size(16.dp), tint = WarningOrange)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isSashEquipped) "REMOVE RED SASH" else "EQUIP RED SASH", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = MutedSlate)
                        }
                                    }
                }
            }
        }

        item {
            // Slang Lexicon List Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SLANG LEXICON (${slangList.size})",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                Button(
                    onClick = onAddSlang,
                    colors = ButtonDefaults.buttonColors(containerColor = SlateGrey, contentColor = OffWhite),
                    modifier = Modifier.testTag("btn_add_slang")
                ) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = "Add Slang", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Teach Slang", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        }

        // List slang terms
        items(slangList) { slang ->
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateGrey),
                border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = slang.term,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan,
                        fontSize = 13.sp
                    )
                    Text(
                        text = slang.definition,
                        fontFamily = FontFamily.Monospace,
                        color = OffWhite.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

// --- TAB 2: OPS TAB (Chat with Gemini + Call Advocacy + Admin co-pilot) ---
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
    val isOffline by viewModel.offlineSlmActive.collectAsState()

    var chatInput by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Active Call Advocacy Row
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "BLOCK 1: CALL ADVOCACY PIPELINE",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { viewModel.toggleCallConsent() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isConsentActive) CyberCrimson else CarbonBlack,
                            contentColor = OffWhite
                        ),
                        modifier = Modifier.testTag("btn_call_consent")
                    ) {
                        Text(
                            if (isConsentActive) "DISCONNECT CALL" else "START SECURE CALL",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }

                    // Tactical delivery toggle (Star vs Lock Pad)
                    IconButton(
                        onClick = { viewModel.toggleAudioOutputMode() },
                        modifier = Modifier
                            .size(40.dp)
                            .background(CarbonBlack, RoundedCornerShape(8.dp))
                    ) {
                        Icon(
                            imageVector = if (audioMode == "Audio") Icons.Filled.StarHalf else Icons.Filled.Lock,
                            contentDescription = "Output Mode",
                            tint = if (audioMode == "Audio") CyberCyan else WarningOrange
                        )
                    }
                }

                if (isConsentActive) {
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.flagTimestampNote() },
                            colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_flag_timestamp")
                        ) {
                            Icon(imageVector = Icons.Filled.AddAlert, contentDescription = "Flag")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Flag Stamp", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }

                        Button(
                            onClick = { viewModel.simulatePostCallProcessing() },
                            enabled = !isOffline,
                            colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("btn_summarize_call")
                        ) {
                            Icon(imageVector = Icons.Filled.Analytics, contentDescription = "Summary")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("End & Extract", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                    if (isOffline) {
                        OfflineNotice("Offline mode is on. Call summaries need Gemini.")
                    }

                    // Display call stream highlights
                    if (callNotes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Live Highlight Feed:",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MutedSlate
                        )
                        callNotes.forEach { note ->
                            Text(
                                text = note,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OffWhite,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }

                if (postCallReport != null) {
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CarbonBlack),
                        border = BorderStroke(1.dp, Color(0x20F97316))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "POST-CALL EXTRACTION COMPLETED:",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = CyberCyan,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = postCallReport!!,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OffWhite
                            )
                        }
                    }
                }
            }
        }

        // Administrative automation co-pilot
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "BLOCK 2: HEAVY ADMIN CO-PILOT",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                Text(
                    "Scan massive fine print and bypass administrative bottlenecks.",
                    color = MutedSlate,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                    
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.triggerDocumentScan("Aflac Injury Claim Form.pdf") },
                        enabled = !isOffline,
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_scan_aflac")
                    ) {
                        Text("Aflac Claim Form", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }

                    Button(
                        onClick = { viewModel.triggerDocumentScan("25-Page Lease Agreement.pdf") },
                        enabled = !isOffline,
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_scan_lease")
                    ) {
                        Text("25-Pg Lease PDF", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                if (isOffline) {
                    OfflineNotice("Offline mode is on. Document scans need Gemini.")
                }

                if (currentDoc != null) {
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Opened File: $currentDoc",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan,
                        fontSize = 12.sp
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    DocumentKickingVisualizer(
                        docName = currentDoc!!,
                        isScanning = (docSummary == null),
                        isSensitive = isSensitiveDoc
                    )

                    if (docSummary != null) {
                    
                        Spacer(modifier = Modifier.height(12.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CarbonBlack),
                            border = BorderStroke(1.dp, if (isSensitiveDoc) CyberCrimson.copy(alpha = 0.5f) else CyberCyan.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = if (isSensitiveDoc) "SENSITIVE MEDICAL BYPASS SUMMARY:" else "CHUCK NORRIS ADMIN BYPASS SUMMARY:",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSensitiveDoc) CyberCrimson else CyberCyan,
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = docSummary!!,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = OffWhite
                                )
                            }
                        }

                    
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.executeEsignature() },
                                colors = ButtonDefaults.buttonColors(containerColor = if (isSensitiveDoc) CyberCrimson else CyberCyan),
                                enabled = adminStep == 1,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_execute_esign")
                            ) {
                                Text("SIGN DOC", color = CarbonBlack, fontFamily = FontFamily.Monospace)
                            }

                            Button(
                                onClick = { viewModel.archiveCompletedDocument() },
                                colors = ButtonDefaults.buttonColors(containerColor = SlateGrey),
                                enabled = adminStep == 2,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_route_doc")
                            ) {
                                Text("ROUTE TO VAULT", color = if (isSensitiveDoc) CyberCrimson else CyberCyan, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }

        // Converse chat area
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 350.dp, max = 500.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    "CONVERSATIONAL PERSONA LOOP",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(CarbonBlack)
                        .padding(8.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(messages) { msg ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (msg.sender == "User") Arrangement.End else Arrangement.Start
                            ) {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (msg.sender == "User") SlateGrey else Color(0x15F97316)
                                    ),
                                    modifier = Modifier.widthIn(max = 260.dp)
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text(
                                            text = msg.sender,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = if (msg.sender == "User") CyberCyan else WarningOrange,
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            text = msg.text,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = OffWhite,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (isChatLoading) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.Start
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = CyberCyan)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = chatInput,
                        onValueChange = { chatInput = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_text_input"),
                        placeholder = { Text("Command the Ninja...", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyberCyan,
                            unfocusedBorderColor = MutedSlate
                        ),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (chatInput.isNotBlank()) {
                                viewModel.sendMessage(chatInput)
                                chatInput = ""
                            }
                        })
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            if (chatInput.isNotBlank()) {
                                viewModel.sendMessage(chatInput)
                                chatInput = ""
                            }
                        },
                        modifier = Modifier
                            .background(CyberCyan, RoundedCornerShape(8.dp))
                            .testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Send,
                            contentDescription = "Send",
                            tint = CarbonBlack,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Says why a button that needs Gemini is greyed out. */
@Composable
private fun OfflineNotice(text: String) {
    Text(
        text = text,
        color = WarningOrange,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        modifier = Modifier.padding(top = 8.dp)
    )
}

// --- TAB 3: BIOSYNC TAB (Wearable sync, Med logs, Tea ceremony breathing) ---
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Biometric Telemetry Card
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "BLOCK 3: BIOMETRIC SLEEP-SYNC",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan,
                        fontSize = 13.sp
                    )
                    
                    // Connection Status Indicator Badge
                    val badgeColor = when (wearableStatus) {
                        "CONNECTING" -> Color(0xFFFFB300)
                        "SYNCING" -> CyberCyan
                        "CONNECTED" -> SuccessGreen
                        "ERROR" -> CyberCrimson
                        else -> MutedSlate
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(badgeColor.copy(alpha = 0.15f))
                            .border(1.dp, badgeColor, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = wearableStatus,
                            color = badgeColor,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp
                        )
                    }
                }
                
                Text(
                    "Event-driven push triggers establish resting heart rate and sleep profiles.",
                    color = MutedSlate,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Top
                ) {
                    // LEFT COLUMN: HEART RATE METRICS
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = "HR",
                            tint = CyberCrimson,
                            modifier = Modifier
                                .size(42.dp)
                                .scale(hrScale)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "$heartRate BPM",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = OffWhite,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Active Pulse",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                        
                        Spacer(modifier = Modifier.height(6.dp))
                        
                        Text(
                            text = "$restingHeartRate BPM",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Resting RHR",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                    }

                    // Vertical Divider
                    Box(
                        modifier = Modifier
                            .height(110.dp)
                            .width(1.dp)
                            .background(Color(0x15FFFFFF))
                    )

                    // RIGHT COLUMN: SLEEP METRICS
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NightlightRound,
                            contentDescription = "Sleep",
                            tint = WarningOrange,
                            modifier = Modifier.size(42.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "$sleepScore/100",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = OffWhite,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Rest Index",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                        
                        Spacer(modifier = Modifier.height(6.dp))
                        
                        Text(
                            text = "${sleepDurationMinutes / 60}h ${sleepDurationMinutes % 60}m",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Sleep Duration",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Custom Sleep Stages Progress Bar
                val deep = deepSleepMinutes
                val rem = (sleepDurationMinutes * 0.22f).toInt()
                val light = (sleepDurationMinutes - deep - rem).coerceAtLeast(0)
                val total = sleepDurationMinutes.toFloat()

                Text(
                    text = "SLEEP STAGE ANALYSIS",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = OffWhite,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF1F2937))
                ) {
                    if (total > 0) {
                        val deepPct = deep.toFloat() / total
                        val remPct = rem.toFloat() / total
                        val lightPct = light.toFloat() / total
                        
                        Box(modifier = Modifier.weight(deepPct.coerceAtLeast(0.01f)).fillMaxHeight().background(CyberCyan))
                        Box(modifier = Modifier.weight(remPct.coerceAtLeast(0.01f)).fillMaxHeight().background(WarningOrange))
                        Box(modifier = Modifier.weight(lightPct.coerceAtLeast(0.01f)).fillMaxHeight().background(MutedSlate))
                    } else {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Gray))
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(CyberCyan))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Deep: ${deep / 60}h ${deep % 60}m",
                            color = MutedSlate,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(WarningOrange))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "REM: ${rem / 60}h ${rem % 60}m",
                            color = MutedSlate,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(MutedSlate))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Light: ${light / 60}h ${light % 60}m",
                            color = MutedSlate,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Last synced: $lastSync",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = OffWhite.copy(alpha = 0.6f)
                    )

                    Button(
                        onClick = { viewModel.triggerSmartwatchSync() },
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                        border = BorderStroke(1.dp, Color(0x30F97316)),
                        modifier = Modifier.testTag("btn_sync_wearable")
                    ) {
                        Text("SYNC WEARABLE", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
        }

        // Intake & medication checklist
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "MEDICATION & DIET LOGISTICS",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                    
                Spacer(modifier = Modifier.height(12.dp))

                medications.forEachIndexed { index, (label, checked) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.toggleMedication(index) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { viewModel.toggleMedication(index) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = CyberCyan,
                                uncheckedColor = MutedSlate
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = label,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = if (checked) OffWhite.copy(alpha = 0.5f) else OffWhite,
                            modifier = Modifier.testTag("med_check_$index")
                        )
                    }
                }
            }
        }

        // Tea Ceremony breathing module
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "THE TEA CEREMONY (DECOMPRESSION)",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Start)
                )
                Text(
                    "Deep 4-7-8 grounding technique to break anxiety loops.",
                    color = MutedSlate,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(24.dp))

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
                        .size(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(breathingRadius)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        CyberCyan.copy(alpha = 0.4f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .border(2.dp, CyberCyan, CircleShape)
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (teaState == "Idle") "RESTED" else teaState.uppercase(),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            fontSize = 14.sp
                        )
                        if (teaTimer > 0) {
                            Text(
                                text = "${teaTimer}s",
                                fontFamily = FontFamily.Monospace,
                                color = OffWhite,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { viewModel.startTeaCeremony() },
                    colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                    border = BorderStroke(1.dp, CyberCyan),
                    enabled = teaState == "Idle",
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_tea_ceremony")
                ) {
                    Icon(imageVector = Icons.Filled.Eco, contentDescription = "Breathe")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Begin 4-7-8 Breathing Cycle", fontFamily = FontFamily.Monospace)
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Vibe Check stress tuner
                Text(
                    "Manual Vibe Tune:",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MutedSlate,
                    modifier = Modifier.align(Alignment.Start)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val stressLevels = listOf("Stable", "Frustrated", "Overwhelmed")
                    stressLevels.forEach { level ->
                        Button(
                            onClick = { viewModel.updateStressLevel(level) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (profile.stressLevel == level) CyberCyan else CarbonBlack
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_vibe_$level")
                        ) {
                            Text(
                                text = level,
                                fontSize = 9.sp,
                                color = if (profile.stressLevel == level) CarbonBlack else OffWhite,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

// --- TAB 4: VAULT TAB (Fraud lock, Sub sniper, Crypto staking canvas chart) ---
@Composable
fun VaultTab(viewModel: CompanionViewModel) {
    val btcPrice by viewModel.btcPrice.collectAsState()
    val btcHistory by viewModel.btcHistory.collectAsState()
    val isFraudLocked by viewModel.isFraudLockdown.collectAsState()
    val subscriptions by viewModel.activeSubscriptions.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Connected Cards Fraud lockdown card
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, if (isFraudLocked) CyberCrimson else Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "BLOCK 4: Connected Card Lock",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (isFraudLocked) CyberCrimson else CyberCyan,
                    fontSize = 13.sp
                )
                Text(
                    "Secure perimeter locks on cards without permanent cancellations.",
                    color = MutedSlate,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isFraudLocked) "CARDS SECURELY FROZEN" else "PERIMETER OPERATIONAL",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (isFraudLocked) CyberCrimson else SuccessGreen,
                            fontSize = 12.sp
                        )
                        Text(
                            "Checks connected banking APIs",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                    }

                    Button(
                        onClick = { viewModel.toggleFraudLockdown() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFraudLocked) SuccessGreen else CyberCrimson
                        ),
                        modifier = Modifier.testTag("btn_fraud_lock")
                    ) {
                        Text(
                            text = if (isFraudLocked) "UNLOCK CARDS" else "FREEZE NOW",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (isFraudLocked) CarbonBlack else Color.White
                        )
                    }
                }
            }
        }

        // Crypto command center + Custom Canvas Staking fluctuation chart
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "CRYPTO STAKING FLUCTUATIONS",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                Text(
                    "Real-time BTC ticker with responsive accessibility monitoring.",
                    color = MutedSlate,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                    
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "BTC/USD: $${String.format("%.2f", btcPrice)}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan,
                        fontSize = 16.sp
                    )

                    Box(
                        modifier = Modifier
                            .background(Color(0x1500E676), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "STAKED: 95% Yield",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = SuccessGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Custom canvas chart tracking the price
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .background(CarbonBlack)
                        .border(1.dp, Color(0x1AFFFFFF))
                ) {
                    if (btcHistory.size > 1) {
                        val min = btcHistory.minOrNull() ?: 0.0
                        val max = btcHistory.maxOrNull() ?: 1.0
                        val diff = if (max == min) 1.0 else max - min

                        val points = btcHistory.mapIndexed { idx, price ->
                            val x = (size.width / (btcHistory.size - 1)) * idx
                            val y = size.height - ((price - min) / diff * (size.height - 20.dp.toPx()) + 10.dp.toPx()).toFloat()
                            Offset(x, y)
                        }

                        // Draw grid lines
                        drawLine(
                            color = Color(0x05FFFFFF),
                            start = Offset(0f, size.height * 0.5f),
                            end = Offset(size.width, size.height * 0.5f)
                        )

                        // Plot fluctuation line
                        val linePath = Path().apply {
                            moveTo(points.first().x, points.first().y)
                            for (i in 1 until points.size) {
                                lineTo(points[i].x, points[i].y)
                            }
                        }
                        drawPath(
                            path = linePath,
                            color = CyberCyan,
                            style = Stroke(width = 3f)
                        )

                        // Plot glowing dot on latest price
                        drawCircle(
                            color = CyberCyan,
                            radius = 6f,
                            center = points.last()
                        )
                    }
                }
            }
        }

        // Subscription Sniper Outflow lists
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "BLOCK 4.2: SUBSCRIPTION SNIPER",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                Text(
                    "Instantly pause dormant outflows draining accounts.",
                    color = MutedSlate,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                    
                Spacer(modifier = Modifier.height(12.dp))

                subscriptions.forEach { sub ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = sub.name,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = OffWhite,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "$${sub.price}/month",
                                fontFamily = FontFamily.Monospace,
                                color = MutedSlate,
                                fontSize = 10.sp
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = sub.status.uppercase(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = when (sub.status) {
                                    "Active" -> SuccessGreen
                                    "Paused" -> WarningOrange
                                    else -> CyberCrimson
                                },
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 8.dp)
                            )

                            Button(
                                onClick = { viewModel.toggleSubscription(sub.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                                border = BorderStroke(1.dp, Color(0x30F97316)),
                                modifier = Modifier
                                    .height(28.dp)
                                    .testTag("btn_snipe_${sub.id}"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (sub.status == "Active") "SNIPE" else "RESTORE",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- TAB 5: TACTICAL TAB (Cypher's Enhancement Pack & audits) ---
@Composable
fun TacticalTab(viewModel: CompanionViewModel) {
    val armorHealth by viewModel.armorHealth.collectAsState()
    val offlineSlm by viewModel.offlineSlmActive.collectAsState()
    val isFocus by viewModel.isFocusActive.collectAsState()
    val isDecoyActive by viewModel.isDecoyActive.collectAsState()

    val clipboardManager = LocalClipboardManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Security Armor Audit
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, if (armorHealth < 80) WarningOrange else Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "PATCHWORK ARMOR (SECURITY AUDIT)",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (armorHealth < 80) WarningOrange else CyberCyan,
                    fontSize = 13.sp
                )
                Text(
                    "Visual armor cracks if OS permits or security boundaries decay.",
                    color = MutedSlate,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Armor Integrity: $armorHealth%",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (armorHealth < 60) CyberCrimson else if (armorHealth < 90) WarningOrange else SuccessGreen,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (armorHealth < 80) "Dented: Permissions audit recommended" else "Pristine: Armor healthy",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                    }

                    Button(
                        onClick = { viewModel.repairArmor() },
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                        border = BorderStroke(1.dp, Color(0x30F97316)),
                        modifier = Modifier.testTag("btn_repair_armor")
                    ) {
                        Text("REPAIR ARMOR", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
        }

        DojoQuizCard(viewModel)

        // Cypher's Tactical Enhancements
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "CYPHER'S TACTICAL UTILITIES",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                    
                Spacer(modifier = Modifier.height(12.dp))

                // Tactical silence (Focus Mode)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Tactical Silence (Focus Mode)",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = OffWhite
                        )
                        Text(
                            "Throttles alerts and background pings for pristine coding workflow.",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                    }
                    Switch(
                        checked = isFocus,
                        onCheckedChange = { viewModel.toggleTacticalSilence() },
                        colors = SwitchDefaults.colors(checkedThumbColor = CyberCyan),
                        modifier = Modifier.testTag("switch_focus")
                    )
                }

                Divider(color = Color(0x1AFFFFFF), modifier = Modifier.padding(vertical = 6.dp))

                // Decoy Vault Spoof File Gen
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Decoy Vault Generator",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = OffWhite
                        )
                        Text(
                            "Generates a directory of 2,500 fake encrypted documents to stall theft.",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                    }
                    Button(
                        onClick = { viewModel.generateDecoyVaults() },
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                        enabled = !isDecoyActive,
                        modifier = Modifier.testTag("btn_decoy_vault")
                    ) {
                        Text(
                            if (isDecoyActive) "GENERATING..." else "GEN SPOOF",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }

                Divider(color = Color(0x1AFFFFFF), modifier = Modifier.padding(vertical = 6.dp))

                // Shadow Sync Clipboard
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Shadow Sync Clipboard",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = OffWhite
                        )
                        Text(
                            "Swallows Pixel clipboard inputs and spits them onto target laptop.",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                    }
                    Button(
                        onClick = {
                            clipboardManager.setText(androidx.compose.ui.text.AnnotatedString("gradle :app:testDebugUnitTest"))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                        modifier = Modifier.testTag("btn_shadow_clip")
                    ) {
                        Text("MOCK SWALLOW", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
        }

        // Ronin Offline Mode
        Card(
            colors = CardDefaults.cardColors(containerColor = SlateGrey),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "BLOCK 11: THE RONIN PROTOCOL",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 13.sp
                )
                Text(
                    "Stops chat, document scans and call summaries from going to Gemini. The ninja can't answer while this is on.",
                    color = MutedSlate,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (offlineSlm) "OFFLINE: Gemini Blocked" else "ONLINE: Gemini Cloud",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (offlineSlm) WarningOrange else SuccessGreen,
                            fontSize = 12.sp
                        )
                        Text(
                            text = if (offlineSlm) "Nothing is sent to Gemini" else "Connected to high-stakes brain",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MutedSlate
                        )
                    }

                    Switch(
                        checked = offlineSlm,
                        onCheckedChange = { viewModel.toggleOfflineSlm() },
                        colors = SwitchDefaults.colors(checkedThumbColor = WarningOrange),
                        modifier = Modifier.testTag("switch_offline_slm")
                    )
                }
            }
        }
    }
}

@Composable
fun DojoQuizCard(viewModel: CompanionViewModel) {
    val card by viewModel.activeQuizCard.collectAsState()
    val feedback by viewModel.quizFeedback.collectAsState()

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateGrey),
        border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "DOJO QUIZ",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = CyberCyan,
                fontSize = 13.sp
            )
            Text(
                "Right answers earn 150 stars. Wrong ones dent your armor.",
                color = MutedSlate,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            card?.let { question ->
                Text(question.question, color = OffWhite, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(8.dp))
                question.options.forEachIndexed { index, option ->
                    Button(
                        onClick = { viewModel.answerQuiz(index) },
                        enabled = feedback == null,
                        colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(option, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            feedback?.let {
                Text(
                    it,
                    color = if (it.startsWith("CORRECT")) SuccessGreen else WarningOrange,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (card == null || feedback != null) {
                Button(
                    onClick = { viewModel.startNewQuiz() },
                    colors = ButtonDefaults.buttonColors(containerColor = CarbonBlack, contentColor = OffWhite),
                    border = BorderStroke(1.dp, Color(0x30F97316))
                ) {
                    Text(
                        if (card == null) "START QUIZ" else "NEXT QUESTION",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }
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

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .background(CarbonBlack, RoundedCornerShape(8.dp))
            .border(
                1.dp, 
                if (isSensitive) CyberCrimson.copy(alpha = 0.4f) else CyberCyan.copy(alpha = 0.4f), 
                RoundedCornerShape(8.dp)
            )
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isScanning) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                // Flying Paper Icon
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = "Document flying",
                    tint = OffWhite,
                    modifier = Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            rotationZ = rotation
                            translationX = -kickOffset.value * 0.2f
                        }
                )
                
                Spacer(modifier = Modifier.width(16.dp))
                
                // Ninja Foot / Kick strike symbol
                Text(
                    text = "👣⚡",
                    fontSize = 28.sp,
                    modifier = Modifier.graphicsLayer {
                        translationX = kickOffset.value * 0.5f
                        scaleX = if (kickOffset.value > 100f) 1.5f else 1.0f
                    }
                )
                
                Spacer(modifier = Modifier.width(16.dp))
                
                Column {
                    Text(
                        text = if (isSensitive) "COMPILING CLINICAL METRICS..." else "CHUCK NORRIS ADMIN BYPASS...",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSensitive) CyberCrimson else CyberCyan
                    )
                    Text(
                        text = if (isSensitive) "Processing HIPAA Protocol safely..." else "KICKING FINE PRINT TO OBLIVION!",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = MutedSlate
                    )
                }
            }
        } else {
            // Static representation of a successfully kicked document
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Kicked",
                        tint = SuccessGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSensitive) "SECURE AUDIT EXTRACTED" else "DOCUMENT BYPASS KICKED SUCCESS!",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SuccessGreen
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isSensitive) "Professional HIPAA summary generated. Tap SIGN DOC." else "Fine print shattered. 3-Bullet bypass active. Direct to signature line ⬇️",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = MutedSlate,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
