package com.example.files

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.data.SETTINGS
import com.example.data.Vault
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GrantsTest {

  @get:Rule val keyStore = PhoneKeyStore()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val kept get() = context.contentResolver.persistedUriPermissions.map { it.uri.toString() }.toSet()

  private fun file(number: Int) = "content://com.example.files/document/$number"

  @Test
  fun `old rights are given back, and those of the folder and of other parts of the app stay`() = runBlocking {
    val tree = "content://com.example.files/tree/sorted"
    val others = "content://com.example.files/document/other"
    for (uri in listOf(tree, others)) context.contentResolver.takePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    Grants(context).take(List(5, ::file) + "/storage/emulated/0/Download/a.pdf")
    assertEquals(7, kept.size)

    Grants(context).keepOnly(setOf(file(3), file(9)))

    assertEquals(setOf(tree, others, file(3)), kept)
  }

  /** Android drops the oldest without a word, and that would be the user's own folder. */
  @Test
  fun `it never takes as many as Android keeps`() = runBlocking {
    Grants(context).take(List(900, ::file))
    assertTrue("${kept.size}", kept.size in 60..450)
  }

  @Test
  fun `the names of the files can't be read on the disk`() = runBlocking {
    Grants(context).take(listOf("content://com.example.files/document/primary%3ADownload%2Fholiday.pdf"))
    for (file in listOf(Vault.FILE, SETTINGS)) assertFalse(context.getSharedPreferences(file, Context.MODE_PRIVATE).all.toString().contains("holiday"))
  }
}
