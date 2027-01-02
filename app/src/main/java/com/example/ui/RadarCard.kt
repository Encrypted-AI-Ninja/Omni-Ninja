package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.files.OrganizerActivity
import com.example.files.Radar
import com.example.files.RadarWatcher
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningOrange

/** The way to the organizer, and the radar that notices when Downloads fills up. */
@Composable
fun RadarCard() {
    val context = LocalContext.current
    val radar = remember { Radar(context) }
    val isOn by radar.watches.changes.collectAsState(radar.watches.isOn)
    val limit by radar.limit.changes.collectAsState(radar.limit.value)
    var visit by remember { mutableIntStateOf(0) }
    var maySee by remember { mutableStateOf(radar.maySee) }
    var count by remember { mutableStateOf<Int?>(null) }
    // The user goes to Android's settings for it, and may come back without having allowed it.
    var isWanted by rememberSaveable { mutableStateOf(false) }

    fun watch(isOn: Boolean) {
        radar.watches.isOn = isOn
        RadarWatcher.follow(context)
    }

    // Without a yes, the pill above the keys still says it.
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val askForFiles = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { visit++ }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visit++ }
    LaunchedEffect(visit) {
        maySee = radar.maySee
        if (maySee && isWanted) watch(true)
        isWanted = false
        count = radar.look()?.size
    }

    ForgedCard {
        Heading("FORENSIC ORGANIZER")
        Gap(8.dp)
        Body("Sorts 50, 60 or more files at once into folders, by what they really are and by your projects. You see a plan first.")
        Gap(14.dp)
        ForgedButton("OPEN THE ORGANIZER", GreenGlassForge, { context.open { OrganizerActivity.intent(context, picksNow = false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) } }, Modifier.fillMaxWidth().testTag("organizer_open"))
        Gap(18.dp)
        CardDivider()
        Gap(18.dp)
        SwitchRow(
            "Downloads radar",
            "Counts the files that lie around in Downloads. When there are too many, a small pill above the keys and a notification without any sound tell you.",
            isOn && maySee,
            {
                when {
                    isOn && maySee -> watch(false)
                    maySee -> {
                        watch(true)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    else -> {
                        isWanted = true
                        radar.permissionPage()?.let { page -> context.open { page } } ?: askForFiles.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                }
            },
            Modifier.testTag("radar_switch"),
        )
        if (!maySee) {
            Gap(8.dp)
            Note(ALL_FILES, Modifier.testTag("radar_permission"))
            return@ForgedCard
        }
        if (isOn) {
            Gap(12.dp)
            Label("Tell me from $limit files on")
            SteelSlider(limit, Radar.LIMITS, step = 5, { radar.limit.value = it; RadarWatcher.follow(context) }, Modifier.semantics { contentDescription = "From how many files on" }.testTag("radar_limit"))
        }
        val waiting = count ?: return@ForgedCard
        Gap(10.dp)
        Note(if (waiting == 0) "Downloads is tidy." else if (waiting == 1) "1 file waits." else "$waiting files wait.", Modifier.testTag("radar_count"), color = if (waiting >= limit) WarningOrange else SuccessGreen)
        if (waiting > 0) {
            Gap(10.dp)
            ForgedButton(if (waiting == 1) "SORT IT" else "SORT THEM", GreenGlassForge, { context.open { OrganizerActivity.forDownloads(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) } }, Modifier.fillMaxWidth().testTag("radar_sort"))
        }
    }
}
