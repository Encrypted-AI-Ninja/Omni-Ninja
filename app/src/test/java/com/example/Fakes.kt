package com.example

import android.security.keystore.KeyGenParameterSpec
import com.example.data.GeminiApiService
import com.example.data.RetrofitClient
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.rules.ExternalResource

/**
 * Stands in for the phone's key store, which Robolectric does not have. Without this rule a test
 * runs on a phone whose key store is broken.
 */
class PhoneKeyStore : ExternalResource() {
  override fun before() {
    keys.clear()
    Security.addProvider(FakeProvider())
  }

  override fun after() = Security.removeProvider(NAME)

  /** What happens when Android loses the key, for example after a faulty update. */
  fun loseKeys() = keys.clear()

  val size
    get() = keys.size

  private class FakeProvider : Provider(NAME, 1.0, "Key store for tests") {
    init {
      put("KeyStore.$NAME", FakeStore::class.java.name)
      put("KeyGenerator.AES", FakeGenerator::class.java.name)
    }
  }

  class FakeGenerator : KeyGeneratorSpi() {
    private lateinit var spec: KeyGenParameterSpec

    override fun engineInit(params: AlgorithmParameterSpec, random: SecureRandom?) {
      spec = params as KeyGenParameterSpec
    }

    override fun engineInit(random: SecureRandom?) = error("needs a KeyGenParameterSpec")

    override fun engineInit(keysize: Int, random: SecureRandom?) = error("needs a KeyGenParameterSpec")

    override fun engineGenerateKey(): SecretKey =
      KeyGenerator.getInstance("AES", "SunJCE").apply { init(spec.keySize) }.generateKey().also {
        keys[spec.keystoreAlias] = it
      }
  }

  class FakeStore : KeyStoreSpi() {
    override fun engineGetKey(alias: String, password: CharArray?): Key? = keys[alias]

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
  }
}

/** Answers in Google's place. Everything up to the network card is the app's real code. */
class FakeGoogle {
  val requests: MutableList<Request> = CopyOnWriteArrayList()
  val calls: MutableList<Call> = CopyOnWriteArrayList()
  var respond: (Request) -> Pair<Int, String> = { 200 to answer("Gemini reply") }

  val api: GeminiApiService =
    RetrofitClient.create(
      RetrofitClient.http
        .newBuilder()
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
    )

  /** Everything that left the phone in this request: address, headers and body. */
  fun sent(index: Int = requests.lastIndex): String {
    val request = requests[index]
    return "${request.url}\n${request.headers}\n${Buffer().also { request.body?.writeTo(it) }.readUtf8()}"
  }

  companion object {
    fun answer(vararg parts: String) =
      """{"candidates":[{"content":{"role":"model","parts":[${parts.joinToString { """{"text":"$it"}""" }}]},"finishReason":"STOP"}]}"""

    fun error(code: Int, status: String, message: String = "", reason: String = "") =
      """{"error":{"code":$code,"message":"$message","status":"$status","details":[{"reason":"$reason"}]}}"""
  }
}
