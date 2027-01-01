package com.example

import android.graphics.Bitmap
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import com.example.data.BrainReply
import com.example.data.ChatService
import com.example.data.ClaudeApiService
import com.example.data.ClaudeClient
import com.example.data.CloudBrain
import com.example.data.GeminiApiService
import com.example.data.LocalModel
import com.example.data.Question
import com.example.data.RetrofitClient
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.security.spec.KeySpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactorySpi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.rules.ExternalResource

/**
 * Stands in for the phone's key store, which Robolectric does not have. Without this rule a test
 * runs on a phone whose key store is broken. Only some phones have a security chip.
 */
class PhoneKeyStore(hasChip: Boolean = false) : ExternalResource() {
  init {
    Companion.hasChip = hasChip
  }

  override fun before() {
    keys.clear()
    inChip.clear()
    isBusy = false
    Security.addProvider(FakeProvider())
  }

  override fun after() = Security.removeProvider(NAME)

  /** What happens when Android loses the key, for example after a faulty update. */
  fun loseKeys() = keys.clear()

  /** The next question to the key store gets no answer, as if it was busy with another app. */
  fun failOnce() {
    isBusy = true
  }

  val size
    get() = keys.size

  private class FakeProvider : Provider(NAME, 1.0, "Key store for tests") {
    init {
      put("KeyStore.$NAME", FakeStore::class.java.name)
      put("KeyGenerator.AES", FakeGenerator::class.java.name)
      put("SecretKeyFactory.AES", FakeFactory::class.java.name)
    }
  }

  class FakeGenerator : KeyGeneratorSpi() {
    private lateinit var spec: KeyGenParameterSpec

    override fun engineInit(params: AlgorithmParameterSpec, random: SecureRandom?) {
      spec = params as KeyGenParameterSpec
    }

    override fun engineInit(random: SecureRandom?) = error("needs a KeyGenParameterSpec")

    override fun engineInit(keysize: Int, random: SecureRandom?) = error("needs a KeyGenParameterSpec")

    override fun engineGenerateKey(): SecretKey {
      if (spec.isStrongBoxBacked && !hasChip) throw StrongBoxUnavailableException()
      return KeyGenerator.getInstance("AES", "SunJCE").apply { init(spec.keySize) }.generateKey().also {
        keys[spec.keystoreAlias] = it
        if (spec.isStrongBoxBacked) inChip += it
      }
    }
  }

  /** Tells where a key is kept. */
  class FakeFactory : SecretKeyFactorySpi() {
    override fun engineGetKeySpec(key: SecretKey, form: Class<*>): KeySpec {
      val level = if (key in inChip) KeyProperties.SECURITY_LEVEL_STRONGBOX else KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT
      val none = emptyArray<String>()
      // Only Android itself makes these.
      return KeyInfo::class.java.constructors.first { it.parameterCount > 0 }.let { make ->
        val values = make.parameterTypes.mapIndexed { i, type ->
          when {
            i == make.parameterCount - 2 -> level
            type == Boolean::class.javaPrimitiveType -> false
            type == Int::class.javaPrimitiveType -> 0
            type == none.javaClass -> none
            else -> null
          }
        }
        make.newInstance(*values.toTypedArray()) as KeySpec
      }
    }

    override fun engineGenerateSecret(spec: KeySpec) = error("not used")

    override fun engineTranslateKey(key: SecretKey) = error("not used")
  }

  class FakeStore : KeyStoreSpi() {
    override fun engineGetKey(alias: String, password: CharArray?): Key? {
      if (isBusy) {
        isBusy = false
        throw UnrecoverableKeyException()
      }
      return keys[alias]
    }

    override fun engineDeleteEntry(alias: String) {
      keys -= alias
    }

    override fun engineContainsAlias(alias: String) = alias in keys

    override fun engineIsKeyEntry(alias: String) = alias in keys

    override fun engineAliases(): Enumeration<String> = Collections.enumeration(keys.keys)

    override fun engineSize() = keys.size

    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit

    override fun engineLoad(param: KeyStore.LoadStoreParameter?) = Unit

    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit

    override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null

    override fun engineGetCertificate(alias: String): Certificate? = null

    override fun engineGetCreationDate(alias: String): Date? = null

    override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<Certificate>?) =
      error("not used")

    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<Certificate>?) = error("not used")

    override fun engineSetCertificateEntry(alias: String, cert: Certificate) = error("not used")

    override fun engineIsCertificateEntry(alias: String) = false

    override fun engineGetCertificateAlias(cert: Certificate): String? = null
  }

  private companion object {
    const val NAME = "AndroidKeyStore"
    val keys = mutableMapOf<String, SecretKey>()
    val inChip = mutableSetOf<SecretKey>()
    var hasChip = false
    var isBusy = false
  }
}

/** Answers in the place of an AI's servers. Everything up to the network card is the app's real code. */
abstract class FakeCloud(first: String) {
  val requests: MutableList<Request> = CopyOnWriteArrayList()
  val calls: MutableList<Call> = CopyOnWriteArrayList()
  var respond: (Request) -> Pair<Int, String> = { 200 to first }

  protected fun OkHttpClient.faked() =
    newBuilder()
      .addInterceptor { chain ->
        calls += chain.call()
        requests += chain.request()
        val (code, body) = respond(chain.request())
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(code)
          .message("")
          .body(body.toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()

  /** Everything that left the phone in this request: address, headers and body. */
  fun sent(index: Int = requests.lastIndex): String {
    val request = requests[index]
    return "${request.url}\n${request.headers}\n${Buffer().also { request.body?.writeTo(it) }.readUtf8()}"
  }
}

class FakeGoogle : FakeCloud(answer("Gemini reply")) {
  val api: GeminiApiService = RetrofitClient.create(RetrofitClient.http.faked())

  companion object {
    fun answer(vararg parts: String) =
      """{"candidates":[{"content":{"role":"model","parts":[${parts.joinToString { """{"text":"$it"}""" }}]},"finishReason":"STOP"}]}"""

    fun error(code: Int, status: String, message: String = "", reason: String = "") =
      """{"error":{"code":$code,"message":"$message","status":"$status","details":[{"reason":"$reason"}]}}"""
  }
}

class FakeAnthropic : FakeCloud(claudeAnswer("Claude reply")) {
  val api: ClaudeApiService = ClaudeClient.create(ClaudeClient.http.faked())
}

fun claudeAnswer(text: String, stopReason: String = "end_turn") =
  """{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-6","content":[{"type":"thinking","thinking":"","signature":"x"},{"type":"text","text":"$text"}],"stop_reason":"$stopReason","usage":{"input_tokens":9,"output_tokens":4}}"""

fun claudeError(type: String, code: String? = null) =
  """{"type":"error","error":{"type":"$type","message":"Some words that may change."${if (code == null) "" else ""","details":{"error_code":"$code"}"""}},"request_id":"req_1"}"""

/** Any server that speaks OpenAI's language: OpenAI itself, Lumo, or a computer at home. */
class FakeChatServer(answer: String = chatAnswer("Vector reply")) : FakeCloud(answer) {
  val chat = ChatService(ChatService.chatHttp.faked())
}

fun chatAnswer(text: String, reason: String = "stop", refusal: String = "null") =
  """{"id":"c1","object":"chat.completion","choices":[{"index":0,"finish_reason":"$reason","message":{"role":"assistant","content":"$text","refusal":$refusal}}]}"""

/** An AI without its servers. Answers with its own [name]. */
class FakeBrain(private val name: String, var respond: suspend (Question) -> BrainReply = { BrainReply.Answer("$name reply") }) : CloudBrain {
  val asked: MutableList<Question> = CopyOnWriteArrayList()
  var checks = 0

  override suspend fun ask(question: Question): BrainReply {
    asked += question
    return respond(question)
  }

  override suspend fun checkKey(): BrainReply {
    checks++
    return BrainReply.Answer("The key works.")
  }
}

/** An AI on the phone itself. */
class FakeModel : LocalModel {
  var status = LocalModel.Status.Ready
  var reply = "Local reply"
  var trouble: LocalModel.Trouble.Kind? = null
  var download: Flow<Float?> = emptyFlow()
  val asked: MutableList<String> = CopyOnWriteArrayList()

  /** Android only serves the app in front. */
  var needsFront = false
  var isInFront = false

  override suspend fun status() = status

  override fun download() = download

  override suspend fun name() = "nano-test"

  override suspend fun answer(prompt: String, picture: Bitmap?): String {
    if (needsFront && !isInFront) throw LocalModel.Trouble(LocalModel.Trouble.Kind.NotInFront)
    trouble?.let { throw LocalModel.Trouble(it) }
    asked += prompt
    return reply
  }
}
