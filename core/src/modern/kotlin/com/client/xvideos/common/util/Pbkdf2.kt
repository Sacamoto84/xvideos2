package com.client.xvideos.common.util

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal fun pbkdf2Sha256(spec: PBEKeySpec): ByteArray =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
