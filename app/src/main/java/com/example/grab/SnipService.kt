package com.example.grab

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.R
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Takes one single picture of the screen and stops at once. Android asks the user every time, and shows a sign in the status bar while
 * it happens.
 */
class SnipService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var isDone = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val permit = intent?.let { IntentCompat.getParcelableExtra(it, PERMIT, Intent::class.java) }
        if (permit == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) manager.createNotificationChannel(NotificationChannel(CHANNEL, "Snips of the screen", NotificationManager.IMPORTANCE_LOW))
        val note = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_cage).setContentTitle("Taking one picture of the screen").build()
        try {
            ServiceCompat.startForeground(this, 13_013, note, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0)
            val projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra(ANSWER, 0), permit) ?: return fail("no permit")
            this.projection = projection
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() = finish(null)
            }, handler)
            // Android's question and the keyboard have to be gone first.
            handler.postDelayed({ open(projection, intent.getIntExtra(WIDTH, 1080), intent.getIntExtra(HEIGHT, 2400), intent.getIntExtra(DENSITY, 420)) }, 450)
            handler.postDelayed({ finish(null) }, 6_000)
        } catch (e: RuntimeException) {
            return fail(e.toString())
        }
        return START_NOT_STICKY
    }

    private fun fail(why: String): Int {
        Log.w("SnipService", why)
        finish(null)
        return START_NOT_STICKY
    }

    private fun open(projection: MediaProjection, width: Int, height: Int, density: Int) {
        if (isDone) return
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        this.reader = reader
        reader.setOnImageAvailableListener({ ready ->
            val picture = ready.acquireLatestImage()?.use { image ->
                val plane = image.planes[0]
                // Rows can be longer than the picture is wide.
                val wide = plane.rowStride / plane.pixelStride
                val whole = Bitmap.createBitmap(wide, height, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(plane.buffer) }
                if (wide == width) whole else Bitmap.createBitmap(whole, 0, 0, width, height)
            }
            if (picture != null) finish(picture)
        }, handler)
        try {
            display = projection.createVirtualDisplay("snip", width, height, density, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, handler)
        } catch (e: RuntimeException) {
            fail(e.toString())
        }
    }

    private fun finish(picture: Bitmap?) {
        if (isDone) return
        isDone = true
        handler.removeCallbacksAndMessages(null)
        display?.release()
        reader?.close()
        projection?.stop()
        pictures.tryEmit(Shot(picture))
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        finish(null)
    }

    /** @property picture null if Android did not let us */
    class Shot(val picture: Bitmap?)

    companion object {
        private const val CHANNEL = "snips"
        private const val PERMIT = "permit"
        private const val ANSWER = "answer"
        private const val WIDTH = "width"
        private const val HEIGHT = "height"
        private const val DENSITY = "density"

        val pictures = MutableSharedFlow<Shot>(extraBufferCapacity = 1)

        fun start(context: Context, answer: Int, permit: Intent, width: Int, height: Int, density: Int) = ContextCompat.startForegroundService(
            context,
            Intent(context, SnipService::class.java).putExtra(ANSWER, answer).putExtra(PERMIT, permit).putExtra(WIDTH, width).putExtra(HEIGHT, height).putExtra(DENSITY, density),
        )
    }
}
