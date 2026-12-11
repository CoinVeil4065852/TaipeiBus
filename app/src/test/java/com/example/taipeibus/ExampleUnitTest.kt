package com.example.taipeibus

import com.example.taipeibus.platform.PlatformAppDeps
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun buildConfig_andComposeAppLinkage_areValid() {
        assertFalse(BuildConfig.BACKEND_BASE_URL.isBlank())
        assertTrue(BuildConfig.BACKEND_BASE_URL.startsWith("http"))
        assertNotNull(PlatformAppDeps::class.java)
    }
}
