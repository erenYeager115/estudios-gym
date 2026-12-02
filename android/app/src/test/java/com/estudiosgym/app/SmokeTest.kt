package com.estudiosgym.app

import org.junit.Assert.assertTrue
import org.junit.Test

class SmokeTest {
    @Test
    fun catalogUrlEndsWithSlash() {
        assertTrue(BuildConfig.CATALOG_URL.endsWith("/"))
    }
}
