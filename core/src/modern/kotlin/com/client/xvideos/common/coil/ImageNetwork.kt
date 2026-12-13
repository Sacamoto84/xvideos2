@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package com.client.xvideos.common.coil

import android.content.Context
import coil3.ImageLoader
import coil3.network.ConnectivityChecker

internal fun imageConnectivityChecker(context: Context) = ConnectivityChecker(context)
internal fun ImageLoader.Builder.withImageDiagnostics() = this
