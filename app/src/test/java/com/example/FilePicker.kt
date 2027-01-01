package com.example

import android.net.Uri
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat

/** Android's file picker, in which the user has already picked. Several files go back as a list. */
class FilePicker(vararg files: Uri?) : ActivityResultRegistryOwner {
  private val files = files.toList()

  override val activityResultRegistry =
    object : ActivityResultRegistry() {
      override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
        val many = "Multiple" in contract.javaClass.simpleName
        dispatchResult(requestCode, if (many) files.filterNotNull() else files.firstOrNull())
      }
    }
}
