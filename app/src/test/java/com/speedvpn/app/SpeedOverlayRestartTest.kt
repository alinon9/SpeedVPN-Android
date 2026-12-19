package com.speedvpn.app

import android.app.Notification
import android.app.Service
import android.content.Intent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 34])
class SpeedOverlayRestartTest {
    @Before
    fun allowOverlay() = ShadowSettings.setCanDrawOverlays(true)

    @After
    fun resetOverlayPermission() = ShadowSettings.setCanDrawOverlays(false)

    @Test
    fun perAppOverlayRequestsRedeliveryOfItsTarget() {
        val controller = Robolectric.buildService(SpeedOverlayService::class.java).create()
        val service = controller.get()
        try {
            val intent = Intent(service, SpeedOverlayService::class.java)
                .putExtra("target_package", "com.example.target")
                .putExtra("target_label", "Target app")
            val result = service.onStartCommand(intent, Service.START_FLAG_REDELIVERY, 1)
            val notification = shadowOf(service).lastForegroundNotification
            assertTrue(notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Target app"))
            assertEquals(Service.START_REDELIVER_INTENT, result)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun missingRestartIntentDoesNotOpenTheGlobalOverlay() {
        val controller = Robolectric.buildService(SpeedOverlayService::class.java).create()
        val service = controller.get()
        try {
            val result = service.onStartCommand(null, 0, 2)
            assertEquals(Service.START_NOT_STICKY, result)
            assertTrue(shadowOf(service).isStoppedBySelf)
            assertNull(shadowOf(service).lastForegroundNotification)
        } finally {
            controller.destroy()
        }
    }
}
