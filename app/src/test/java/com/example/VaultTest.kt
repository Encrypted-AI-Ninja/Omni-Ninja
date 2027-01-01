package com.example

import android.app.Application
import android.content.Context
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import com.example.data.Vault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VaultTest {

  @get:Rule val phoneKeyStore = PhoneKeyStore()

  private val application = ApplicationProvider.getApplicationContext<Application>()
  private val onDisk = application.getSharedPreferences(Vault.FILE, Context.MODE_PRIVATE)

  @Test
  fun `what goes in comes out after a restart`() = runBlocking {
    assertTrue(Vault(application).write("note", "my secret 🥷 ❤️"))

    assertEquals("my secret 🥷 ❤️", Vault(application).read("note"))
  }

  @Test
  fun `the file holds nothing readable, and the same secret never looks the same twice`() = runBlocking {
    Vault(application).write("note", "my secret")
    val first = onDisk.getString("note", null)!!
    Vault(application).write("note", "my secret")

    assertFalse(onDisk.all.toString().contains("secret"))
    assertFalse("only packed, not encrypted", String(android.util.Base64.decode(first, 0)).contains("secret"))
    assertNotEquals(first, onDisk.getString("note", null))
  }

  @Test
  fun `a secret that was changed or moved on the disk counts as missing`() = runBlocking {
    Vault(application).write("note", "my secret")
    val sealed = onDisk.getString("note", null)!!

    onDisk.edit().putString("other", sealed).putString("note", sealed.reversed()).commit()

    assertNull("moved", Vault(application).read("other"))
    assertNull("changed", Vault(application).read("note"))
  }

  @Test
  fun `when the phone loses the key, old secrets count as missing and new ones work`() = runBlocking {
    Vault(application).write("note", "my secret")

    phoneKeyStore.loseKeys()

    assertNull(Vault(application).read("note"))
    assertTrue(Vault(application).write("note", "a new secret"))
    assertEquals("a new secret", Vault(application).read("note"))
  }

  @Test
  fun `erasing takes every secret and the key with it`() = runBlocking {
    Vault(application).write("note", "my secret")
    Vault(application).write("other", "another secret")

    Vault(application).eraseAll()

    assertEquals(emptyMap<String, Any>(), onDisk.all)
    assertEquals("the key is still there", 0, phoneKeyStore.size)
    assertNull(Vault(application).read("note"))
  }

  @Test
  fun `a screen that shows a secret hears about changes made elsewhere`() = runBlocking {
    val shown = Vault(application).values("note")
    assertNull(shown.first())

    Vault(application).write("note", "my secret")
    assertEquals("my secret", shown.first { it != null })

    Vault(application).eraseAll()
    assertNull(shown.first { it == null })
  }

  /** The secrets are locked to this phone, so a copy in the cloud or on a new phone is useless. */
  @Test
  fun `the vault stays out of backups and out of the move to a new phone`() {
    assertEquals(mapOf("full-backup-content" to "${Vault.FILE}.xml"), excluded(R.xml.backup_rules))
    assertEquals(
      mapOf("cloud-backup" to "${Vault.FILE}.xml", "device-transfer" to "${Vault.FILE}.xml"),
      excluded(R.xml.data_extraction_rules),
    )
  }

  /** The settings file that each part of the rules leaves out. */
  private fun excluded(rules: Int): Map<String, String> {
    val found = mutableMapOf<String, String>()
    var part = ""
    val parser: XmlResourceParser = application.resources.getXml(rules)
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
      if (parser.eventType != XmlPullParser.START_TAG) continue
      if (parser.name == "exclude" && parser.getAttributeValue(null, "domain") == "sharedpref") {
        found[part] = parser.getAttributeValue(null, "path")
      } else {
        part = parser.name
      }
    }
    return found
  }
}

/** Some phones have a key store that does not work. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrokenKeyStoreTest {
  @Test
  fun `a broken key store does not crash the app or save a secret in the open`() = runBlocking {
    val application = ApplicationProvider.getApplicationContext<Application>()

    assertFalse("claims it was saved", Vault(application).write("note", "my secret"))

    assertNull(Vault(application).read("note"))
    assertEquals(emptyMap<String, Any>(), application.getSharedPreferences(Vault.FILE, Context.MODE_PRIVATE).all)
    Vault(application).eraseAll()
  }
}
