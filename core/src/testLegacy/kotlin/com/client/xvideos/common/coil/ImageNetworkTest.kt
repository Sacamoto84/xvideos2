@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package com.client.xvideos.common.coil

import coil3.network.ConnectivityChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageNetworkTest {
    @Test
    fun existingLoaderTriesLocalProxyEvenWhenSystemReportsOffline() {
        var online = false
        var proxy = false
        val checker = proxyAwareConnectivity(ConnectivityChecker { online }) { proxy }
        assertFalse(checker.isOnline())
        proxy = true
        assertTrue(checker.isOnline())
        proxy = false
        assertFalse(checker.isOnline())
        online = true
        assertTrue(checker.isOnline())
    }
}
