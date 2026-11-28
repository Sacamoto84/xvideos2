package com.client.xvideos.r.common.export

import android.opengl.GLES30 as GL
import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
internal fun createExportTexture(width: Int, height: Int): GlTextureInfo {
    val texture = GlUtil.createTexture(width, height, false)
    try {
        return GlTextureInfo(texture, GlUtil.createFboForTexture(texture), -1, width, height)
    } catch (error: Exception) {
        GlUtil.deleteTexture(texture)
        throw error
    }
}

@OptIn(UnstableApi::class)
internal fun copyExportTexture(source: GlTextureInfo, target: GlTextureInfo, filter: Int = GL.GL_NEAREST) {
    val temporary = source.fboId < 0
    val sourceFbo = if (temporary) GlUtil.createFboForTexture(source.texId) else source.fboId
    try {
        GL.glBindFramebuffer(GL.GL_READ_FRAMEBUFFER, sourceFbo)
        GL.glBindFramebuffer(GL.GL_DRAW_FRAMEBUFFER, target.fboId)
        GL.glBlitFramebuffer(
            0, 0, source.width, source.height, 0, 0, target.width, target.height, GL.GL_COLOR_BUFFER_BIT, filter,
        )
        GlUtil.checkGlError()
    } finally {
        if (temporary) GlUtil.deleteFbo(sourceFbo)
    }
}
