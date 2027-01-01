package com.example.grab

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Point
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.lifecycleScope
import com.example.setDarkContent
import com.example.ui.Body
import com.example.ui.CarbonGoldForge
import com.example.ui.CarbonRedForge
import com.example.ui.ForgedButton
import com.example.ui.SmallSteelForge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Takes a picture of the screen and lets the user cut out a piece of it: as a picture, or only the words in it. */
class SnipActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val permit = result.data
        if (result.resultCode != RESULT_OK || permit == null) return@registerForActivityResult finish()
        lifecycleScope.launch {
            val size = screen()
            // This screen is see-through, so the picture shows the app behind it.
            launch { SnipService.start(this@SnipActivity, result.resultCode, permit, size.x, size.y, resources.configuration.densityDpi) }
            val picture = SnipService.pictures.first().picture
            if (picture == null) {
                Toast.makeText(this@SnipActivity, "Android did not hand out a picture of the screen.", Toast.LENGTH_LONG).show()
                return@launch finish()
            }
            setDarkContent { SnipPage(picture, wantsText = intent.getBooleanExtra(TEXT, false), ::finish) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A picture that was lost when Android threw us out can't be taken again without asking.
        if (savedInstanceState != null) return finish()
        val manager = getSystemService(MediaProjectionManager::class.java)
        ask.launch(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else manager.createScreenCaptureIntent(),
        )
    }

    private fun screen() = Point().also {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.maximumWindowMetrics.bounds.run { it.set(width(), height()) }
        } else {
            @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealSize(it)
        }
    }

    companion object {
        private const val TEXT = "text"

        fun intent(context: Context, wantsText: Boolean): Intent = Intent(context, SnipActivity::class.java).putExtra(TEXT, wantsText)
    }
}

/** The picture of the screen, with a frame that the finger draws. */
@Composable
internal fun SnipPage(picture: Bitmap, wantsText: Boolean, onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val catches = remember { Catches(context) }
    val scope = rememberCoroutineScope()
    val image = remember(picture) { picture.asImageBitmap() }
    var room by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember { mutableStateOf<Rect?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    BackHandler(onBack = onDone)

    fun take(asText: Boolean) {
        isBusy = true
        scope.launch {
            val piece = cut(picture, frame, room)
            if (asText) {
                val words = TextReader.of(context).read(piece)
                when {
                    words == null -> Toast.makeText(context, "Reading pictures does not work on this phone.", Toast.LENGTH_LONG).show()
                    words.isBlank() -> Toast.makeText(context, "I can't see any words in there.", Toast.LENGTH_LONG).show()
                    else -> catches.add(words)
                }
            } else {
                catches.add(piece, "Snip_${SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date())}.png")
            }
            onDone()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(
            Modifier.fillMaxSize().testTag("snip_picture").semantics { contentDescription = "Your screen. Draw a frame around what you want." }
                .onSizeChanged { room = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        // The frame begins where the finger came down, and not where Android was sure that it moves.
                        val start = awaitFirstDown().also { frame = null }
                        fun stretch(to: Offset) {
                            frame = Rect(min(start.position.x, to.x), min(start.position.y, to.y), max(start.position.x, to.x), max(start.position.y, to.y))
                        }
                        val moved = awaitTouchSlopOrCancellation(start.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
                        stretch(moved.position)
                        drag(moved.id) {
                            stretch(it.position)
                            it.consume()
                        }
                    }
                },
        ) {
            val place = fit(IntSize(picture.width, picture.height), room)
            drawImage(image, dstOffset = IntOffset(place.left.roundToInt(), place.top.roundToInt()), dstSize = IntSize(place.width.roundToInt(), place.height.roundToInt()))
            val cut = frame
            if (cut == null) return@Canvas drawRect(Color.Black, alpha = 0.25f)
            clipRect(cut.left, cut.top, cut.right, cut.bottom, ClipOp.Difference) { drawRect(Color.Black, alpha = 0.6f) }
            drawRect(Color(0xFF78F5A8), cut.topLeft, Size(cut.width, cut.height), style = Stroke(2.dp.toPx()))
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.72f)).safeDrawingPadding().padding(12.dp), Arrangement.spacedBy(9.dp)) {
            Body(if (isBusy) "One moment..." else if (frame == null) "Draw a frame around what you want, or take the whole screen." else "Got it. What do you want from it?")
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(9.dp)) {
                ForgedButton("PICTURE", if (wantsText) SmallSteelForge else CarbonGoldForge, { take(asText = false) }, Modifier.weight(1f).testTag("snip_as_picture"), enabled = !isBusy)
                ForgedButton("WORDS", if (wantsText) CarbonGoldForge else SmallSteelForge, { take(asText = true) }, Modifier.weight(1f).testTag("snip_as_text"), enabled = !isBusy)
                ForgedButton("CANCEL", CarbonRedForge, onDone, Modifier.weight(1f), enabled = !isBusy)
            }
        }
    }
}

/** Where a picture of this size stands in the room: as large as possible, and in the middle. */
internal fun fit(size: IntSize, room: IntSize): Rect {
    if (size.width == 0 || size.height == 0) return Rect.Zero
    val scale = min(room.width.toFloat() / size.width, room.height.toFloat() / size.height)
    val whole = size.toSize() * scale
    return Rect(Offset((room.width - whole.width) / 2, (room.height - whole.height) / 2), whole)
}

/** The piece of the picture inside the frame, or all of it if the frame is too small to be meant. */
internal fun cut(picture: Bitmap, frame: Rect?, room: IntSize): Bitmap {
    val place = fit(IntSize(picture.width, picture.height), room)
    val inside = frame?.intersect(place)?.takeIf { it.width > 12 && it.height > 12 } ?: return picture
    val scale = picture.width / place.width
    val left = ((inside.left - place.left) * scale).roundToInt().coerceIn(0, picture.width - 1)
    val top = ((inside.top - place.top) * scale).roundToInt().coerceIn(0, picture.height - 1)
    return Bitmap.createBitmap(picture, left, top, (inside.width * scale).roundToInt().coerceIn(1, picture.width - left), (inside.height * scale).roundToInt().coerceIn(1, picture.height - top))
}
