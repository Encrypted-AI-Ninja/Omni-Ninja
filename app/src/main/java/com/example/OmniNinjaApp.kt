package com.example

import android.app.Application
import com.example.debug.CrashKeeper
import com.example.debug.RoninDebugChopperWorker
import com.example.files.Radar
import com.example.files.RadarWatcher

/** Starts before everything else: the app, the floating ninja and the keyboard. Open for the tests, which clean up after each other. */
open class OmniNinjaApp : Application() {
  override fun onCreate() {
    super.onCreate()
    CrashKeeper.install(this)
    RoninDebugChopperWorker.startAfterCrash(this)
    if (Radar(this).watches.isOn) RadarWatcher.follow(this)
  }
}
