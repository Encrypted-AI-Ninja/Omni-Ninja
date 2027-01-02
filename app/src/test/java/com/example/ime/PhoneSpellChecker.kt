package com.example.ime

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SpellCheckerSession.SpellCheckerSessionListener
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import java.util.Locale
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/**
 * The spell checker of the test phone. It knows the typos that a test gives it, and answers a little later. The file
 * robolectric.properties puts it in the place of the real one for all tests of this package.
 */
@Implements(TextServicesManager::class)
class PhoneSpellChecker {

  @Implementation
  protected fun newSpellCheckerSession(
    extras: Bundle?,
    language: Locale?,
    listener: SpellCheckerSessionListener,
    usesPhoneSettings: Boolean,
  ): SpellCheckerSession? {
    if (!isSwitchedOn) return null
    open++
    return Shadow.newInstanceOf(SpellCheckerSession::class.java).also { Shadow.extract<Session>(it).listener = listener }
  }

  @Implements(SpellCheckerSession::class)
  class Session {
    lateinit var listener: SpellCheckerSessionListener

    @Implementation
    protected fun getSentenceSuggestions(texts: Array<TextInfo>, limit: Int) {
      for (text in texts) {
        asked += text.text
        Handler(Looper.getMainLooper()).post { listener.onGetSentenceSuggestions(arrayOf(check(text))) }
      }
    }

    @Implementation
    protected fun close() {
      open--
    }

    private fun check(text: TextInfo): SentenceSuggestionsInfo {
      val word = text.text
      val better = (sureTypos[word]?.let { listOf(it) } ?: typos[word]).orEmpty()
      val verdict =
        when (word) {
          in sureTypos -> SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO or SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS
          in typos -> SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO
          else -> SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY
        }
      val answer = SuggestionsInfo(verdict, better.toTypedArray(), text.cookie, text.sequence)
      return SentenceSuggestionsInfo(arrayOf(answer), intArrayOf(0), intArrayOf(word.length))
    }
  }

  companion object {
    /** The test phone has no such service of its own. */
    fun addTo(context: Application) =
      shadowOf(context).setSystemService(Context.TEXT_SERVICES_MANAGER_SERVICE, Shadow.newInstanceOf(TextServicesManager::class.java))

    var isSwitchedOn = true

    /** What a word could have been. */
    val typos = mutableMapOf<String, List<String>>()

    /** What a word surely should have been. */
    val sureTypos = mutableMapOf<String, String>()

    /** All words that left the keyboard. */
    val asked = mutableListOf<String>()

    /** How many conversations with the spell checker are going on. */
    var open = 0
      private set

    /** Call this after a test that changed something here. */
    fun reset() {
      isSwitchedOn = true
      typos.clear()
      sureTypos.clear()
      asked.clear()
      open = 0
    }
  }
}
