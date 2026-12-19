package com.speedvpn.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthSessionGenerationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun expiredResponseCannotClearANewerSessionGeneration() = runBlocking {
        Auth.signOut(context)
        val old = requireNotNull(runCatching { Auth.accessToken(context) }.exceptionOrNull() as? ApiException)
        Auth.signOut(context)
        val current = requireNotNull(runCatching { Auth.accessToken(context) }.exceptionOrNull() as? ApiException)
        assertFalse(Auth.signOutIfCurrent(context, old))
        assertTrue(Auth.signOutIfCurrent(context, current))
        assertFalse(Auth.signOutIfCurrent(context, current))
    }
}
