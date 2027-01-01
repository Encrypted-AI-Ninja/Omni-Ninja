package com.example

import android.app.Application
import com.example.debug.CrashKeeper
import com.example.debug.RoninDebugChopperWorker

/** Starts before everything else: the app, the floating ninja and the keyboard. */
class OmniNinjaApp : Application() {
  override fun onCreate() {
    super.onCreate()
    CrashKeeper.install(this)
    RoninDebugChopperWorker.startAfterCrash(this)
  }
}
