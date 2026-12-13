package com.example.myhealth.health

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class HealthBackgroundTest {
    @Test fun realWorkerReadsInBackground() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveHealthConnect") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val client = HealthConnectClient.getOrCreate(context)
        assertTrue(HealthSync.enabled(context))
        assertTrue(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in client.permissionController.getGrantedPermissions())
        val before = HealthStore(context).use { it.state("last_sync") }
        val manager = WorkManager.getInstance(context)
        val work = OneTimeWorkRequest.Builder(HealthSyncWorker::class.java).build()
        try {
            manager.enqueue(work).result.get(10, TimeUnit.SECONDS)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
            var state: WorkInfo.State?
            do {
                state = manager.getWorkInfoById(work.id).get(5, TimeUnit.SECONDS)?.state
                if (state?.isFinished == true) break
                Thread.sleep(100)
            } while (System.nanoTime() < deadline)
            assertEquals(WorkInfo.State.SUCCEEDED, state)
            val after = HealthStore(context).use { it.state("last_sync") }
            assertNotNull(after)
            assertNotEquals(before, after)
        } finally { manager.cancelWorkById(work.id) }
    }
}
