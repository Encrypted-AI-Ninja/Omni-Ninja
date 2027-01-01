package com.example.debug

import android.Manifest
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.os.Looper
import android.os.PersistableBundle
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import com.example.PhoneKeyStore
import com.example.OmniNinjaApp
import com.example.data.Pathways
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoninDebugChopperWorkerTest {

  @get:Rule val keyStore = PhoneKeyStore()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val jobs
    get() = context.getSystemService(JobScheduler::class.java).allPendingJobs

  @Before
  fun addFolder() {
    forgetSharedFolders()
    PhoneFiles.add(context)
  }

  @Test
  fun `the app looks for a crash at each start`() {
    assertEquals(OmniNinjaApp::class.java, context.javaClass)
    end(ApplicationExitInfo.REASON_CRASH, time = 1_000)

    context.onCreate()

    assertEquals(RoninDebugChopperWorker::class.java.name, jobs.single().service.className)
  }

  /** While the app is starting, a slow phone has no time for a job, and Android would call the app frozen. */
  @Test
  fun `the worker lets the app start first`() {
    end(ApplicationExitInfo.REASON_CRASH, time = 1_000)
    start()

    val job = jobs.single()
    assertTrue("after ${job.minLatencyMillis} ms", job.minLatencyMillis >= 15_000)
    assertTrue("at last after ${job.maxExecutionDelayMillis} ms", job.maxExecutionDelayMillis in 15_001..120_000)
  }

  @Test
  fun `each crash makes one drop, and an ordinary end makes none`() {
    end(ApplicationExitInfo.REASON_USER_REQUESTED, time = 1_000)
    start()
    assertEquals(0, jobs.size)

    end(ApplicationExitInfo.REASON_CRASH, time = 2_000)
    start()
    assertEquals(1, jobs.size)

    work()
    start()
    assertEquals("the same crash again", 0, jobs.size)

    end(ApplicationExitInfo.REASON_ANR, time = 3_000)
    start()
    assertEquals(1, jobs.size)
  }

  @Test
  fun `a worker that Android never let start is sent again`() {
    end(ApplicationExitInfo.REASON_CRASH, time = 1_000)
    start()
    context.getSystemService(JobScheduler::class.java).cancelAll()

    start()

    assertEquals(1, jobs.size)
  }

  @Test
  fun `a drop that breaks is not tried over and over`() {
    end(ApplicationExitInfo.REASON_CRASH, time = 1_000)
    start()
    work { DebugDrop(context) { error("broken") } }

    start()

    assertEquals(0, jobs.size)
  }

  @Test
  fun `nothing happens by itself while pathway B is off`() {
    Pathways(context).handoff.isOn = false
    end(ApplicationExitInfo.REASON_CRASH, time = 1_000)
    start()

    assertEquals(0, jobs.size)
  }

  @Test
  @Config(sdk = [29])
  fun `an older phone has no reasons to look at`() {
    start()
    assertEquals(0, jobs.size)
  }

  @Test
  fun `the worker makes the drop and shows three ways to share it`() {
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    work()

    val notification = notifications().single()
    assertEquals(listOf("CLAUDE", "PROTON DRIVE", "GOOGLE DRIVE"), notification.actions.map { it.title })
    val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    assertTrue(text, "Omni Ninja crashed." in text && "Documents/OmniNinja_Debug_Drop" in text)
    for (action in notification.actions) assertTrue(shadowOf(action.actionIntent).isActivity && shadowOf(action.actionIntent).isImmutable)
  }

  @Test
  fun `without the permission there is a drop but no notification`() {
    work()

    assertEquals(0, notifications().size)
    assertEquals(5, DebugDrop(context).latest()!!.files.size)
  }

  @Test
  fun `a drop that fails does not crash the app again`() {
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    work { DebugDrop(context) { error("broken") } }

    assertEquals(0, notifications().size)
  }

  @Test
  fun `a wipe leaves no drop, no notification and no crash to come back to`() = runBlocking {
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    work()
    CrashKeeper.keep(context, Thread.currentThread(), IllegalStateException("private"), next = null)
    end(ApplicationExitInfo.REASON_CRASH, time = 1_000)
    start()
    assertEquals(listOf(1, 1), listOf(jobs.size, notifications().size))

    RoninDebugChopperWorker.wipe(context)
    assertEquals(listOf(0, 0), listOf(jobs.size, notifications().size))
    assertNull(DebugDrop(context).latest())
    assertNull(CrashKeeper.last(context))

    start()
    assertEquals("the crash from before the wipe came back", 0, jobs.size)
  }

  private fun work(drop: () -> DebugDrop = { DebugDrop(context) { emptyList() } }) {
    val worker = Robolectric.buildService(RoninDebugChopperWorker::class.java).create()
    worker.get().drop = drop
    val job = ReflectionHelpers.newInstance(JobParameters::class.java)
    ReflectionHelpers.setField(job, "extras", jobs.singleOrNull()?.extras ?: PersistableBundle())
    context.getSystemService(JobScheduler::class.java).cancelAll()
    worker.get().onStartJob(job)
    val end = System.currentTimeMillis() + 10_000
    while (!shadowOf(worker.get()).isJobFinished && System.currentTimeMillis() < end) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    assertTrue("not done", shadowOf(worker.get()).isJobFinished)
    worker.destroy()
  }

  private fun notifications(): List<Notification> = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

  private fun start() = RoninDebugChopperWorker.startAfterCrash(context)

  private fun end(reason: Int, time: Long) {
    shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
      ApplicationExitInfoBuilder.newBuilder().setReason(reason).setTimestamp(time).setPackageUid(Process.myUid())
        .setProcessName(context.packageName).build(),
    )
  }
}
