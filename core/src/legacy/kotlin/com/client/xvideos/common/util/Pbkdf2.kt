package com.client.xvideos.common.util

import org.bouncycastle.crypto.PBEParametersGenerator
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.params.KeyParameter
import javax.crypto.spec.PBEKeySpec

// Тот же формат ключей для замка и резервных копий, без смены провайдера процесса.
internal fun pbkdf2Sha256(spec: PBEKeySpec): ByteArray {
    val chars = spec.password
    val password = try {
        PBEParametersGenerator.PKCS5PasswordToUTF8Bytes(chars)
    } finally {
        chars.fill('\u0000')
    }
    return try {
        val generator = PKCS5S2ParametersGenerator(SHA256Digest())
        generator.init(password, spec.salt, spec.iterationCount)
        (generator.generateDerivedParameters(spec.keyLength) as KeyParameter).key
    } finally {
        password.fill(0)
    }
}
