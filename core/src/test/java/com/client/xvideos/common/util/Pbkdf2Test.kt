package com.client.xvideos.common.util

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class Pbkdf2Test {
    @Test
    fun matchesPlatformForUnicodeBackupPassword() {
        val spec = PBEKeySpec("Пароль 🔐".toCharArray(), ByteArray(16) { it.toByte() }, 120_000, 256)
        val reference = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        assertArrayEquals(reference.encoded, pbkdf2Sha256(spec))
    }
}
