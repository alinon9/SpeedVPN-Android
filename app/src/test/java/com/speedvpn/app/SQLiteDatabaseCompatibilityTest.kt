package com.speedvpn.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24])
class SQLiteDatabaseCompatibilityTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun speedProfilesCanBeWrittenAndReadBeforeApi29() {
        val profile = SpeedProfile("com.example.profile", true, 8_000L, 400L, 1L)
        AiRepository.upsertSpeedProfile(context, profile)
        assertEquals(profile, AiRepository.getSpeedProfile(context, profile.packageName))
    }

    @Test
    fun diagnosticEventsCanBeWrittenAndReadBeforeApi29() {
        DiagnosticsRepository.record(context, "INFO", "Compatibility", "SQLITE_HELPER", "sample")
        assertEquals("sample", DiagnosticsRepository.recent(context).first { it.eventType == "SQLITE_HELPER" }.message)
    }

    @Test
    fun usageQuotasCanBeWrittenAndReadBeforeApi29() {
        val packageName = "com.example.quota.legacy"
        UsageRepository.setQuotaPolicy(context, packageName, "Legacy", 20008, QuotaType.DAILY, 300L)
        assertEquals(300L, UsageRepository.readQuotaPolicies(context, packageName).single().limitBytes)
    }
}
