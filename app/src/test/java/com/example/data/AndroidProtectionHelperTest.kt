package com.example.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidProtectionHelperTest {

    @Test
    fun detectRootIndicators_flagsTestKeysOrSuBinary() {
        assertTrue(
            AndroidProtectionHelper.detectRootIndicators(
                buildTags = "test-keys",
                fileExists = { false }
            )
        )
        assertTrue(
            AndroidProtectionHelper.detectRootIndicators(
                buildTags = "release-keys",
                fileExists = { it == "/system/xbin/su" }
            )
        )
    }

    @Test
    fun detectRootIndicators_cleanOnReleaseKeysWithoutSu() {
        assertFalse(
            AndroidProtectionHelper.detectRootIndicators(
                buildTags = "release-keys",
                fileExists = { false }
            )
        )
    }
}
