package com.example.files

import android.os.Environment
import org.junit.rules.ExternalResource
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowEnvironment

/** A phone on which the user can allow access to all files. Robolectric's own does not know that switch. Needs [AllFilesSwitch]. */
@Implements(Environment::class)
class AllFiles : ShadowEnvironment() {
  companion object {
    @JvmField var isAllowed = false

    /** While a memory card is being taken out, Android's own code breaks down here. */
    @JvmField var isBroken = false

    @Implementation
    @JvmStatic
    fun isExternalStorageManager(): Boolean = if (isBroken) throw ArrayIndexOutOfBoundsException() else isAllowed
  }
}

/** Puts the switch back for the next test. */
class AllFilesSwitch(private val isAllowed: Boolean = true) : ExternalResource() {
  override fun before() {
    AllFiles.isAllowed = isAllowed
    AllFiles.isBroken = false
    // On a real phone, Downloads and Documents lie in the storage. Robolectric has another place for them.
    ShadowEnvironment.setExternalStoragePublicDirectory(Environment.getExternalStorageDirectory().toPath())
  }
}
