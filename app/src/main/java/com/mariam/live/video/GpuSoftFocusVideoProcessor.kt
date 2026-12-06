package com.mariam.live.video

import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.view.Surface
import io.livekit.android.room.track.video.NoDropVideoProcessor
import livekit.org.webrtc.EglBase
import livekit.org.webrtc.EglRenderer
import livekit.org.webrtc.GlRectDrawer
import livekit.org.webrtc.GlShader
import livekit.org.webrtc.GlUtil
import livekit.org.webrtc.RendererCommon
import livekit.org.webrtc.SurfaceTextureHelper
import livekit.org.webrtc.VideoFrame
import livekit.org.webrtc.VideoSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * GPU-only soft-focus processor for the outgoing LiveKit camera track.
 *
 * This is deliberately a first-stage image effect, not face-aware skin segmentation:
 * it softens the complete frame. It consumes OES textures in the EGL render callback
 * and returns frames through SurfaceTextureHelper without RGBA readback to the CPU.
 */
class GpuSoftFocusVideoProcessor(
    eglBase: EglBase,
    initialStrength: Float = 0.0f,
    initialFilter: Int = 0,
) : NoDropVideoProcessor() {

    private val targetSink = AtomicReference<VideoSink?>()
    private val isDisposed = AtomicBoolean(false)
    private val helper = SurfaceTextureHelper.create(
        "BAKLive-GpuSoftFocus",
        eglBase.eglBaseContext,
    )
    private val outputSurface = Surface(helper.surfaceTexture)
    private val drawer = SoftFocusGlDrawer(initialStrength, initialFilter)
    private val renderer = EglRenderer("BAKLive-GpuSoftFocus").apply {
        init(eglBase.eglBaseContext, EglBase.CONFIG_PLAIN, drawer)
        createEglSurface(outputSurface)
    }

    @Volatile
    var enabled: Boolean = false

    var strength: Float
        get() = drawer.strength
        set(value) {
            drawer.strength = value.coerceIn(0f, 1f)
        }

    var filterMode: Int
        get() = drawer.filterMode
        set(value) {
            drawer.filterMode = value.coerceIn(0, 3)
        }

    override fun setSink(sink: VideoSink?) {
        targetSink.set(sink)
    }

    override fun onCapturerStarted(started: Boolean) {
        if (isDisposed.get()) return
        helper.stopListening()
        if (started) {
            helper.startListening { outputFrame ->
                targetSink.get()?.onFrame(outputFrame)
            }
        }
    }

    override fun onCapturerStopped() {
        helper.stopListening()
    }

    override fun onFrameCaptured(frame: VideoFrame) {
        if (isDisposed.get()) return
        if (!enabled || (strength <= 0f && filterMode == 0)) {
            targetSink.get()?.onFrame(frame)
            return
        }

        try {
            frame.retain()
        } catch (_: Exception) {
            return
        }

        val posted = helper.handler.post {
            try {
                if (!isDisposed.get()) renderer.onFrame(frame)
            } finally {
                frame.release()
            }
        }
        if (!posted) frame.release()
    }

    fun dispose() {
        if (!isDisposed.compareAndSet(false, true)) return
        helper.stopListening()
        helper.dispose()
        outputSurface.release()
        renderer.release()
        drawer.release()
        targetSink.set(null)
    }

    private class SoftFocusGlDrawer(initialStrength: Float, initialFilter: Int = 0) : RendererCommon.GlDrawer {
        @Volatile
        var strength: Float = initialStrength.coerceIn(0f, 1f)
        @Volatile
        var filterMode: Int = initialFilter.coerceIn(0, 3)

        private val fallback = GlRectDrawer()
        private var shader: GlShader? = null
        private var positionLocation = -1
        private var texCoordLocation = -1
        private var matrixLocation = -1
        private var textureLocation = -1
        private var texelLocation = -1
        private var amountLocation = -1
        private var filterLocation = -1

        private val vertices: FloatBuffer = directBuffer(
            floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f),
        )
        private val texCoords: FloatBuffer = directBuffer(
            floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f),
        )

        override fun drawOes(
            oesTextureId: Int,
            texMatrix: FloatArray,
            frameWidth: Int,
            frameHeight: Int,
            viewportX: Int,
            viewportY: Int,
            viewportWidth: Int,
            viewportHeight: Int,
        ) {
            ensureProgram()
            val program = shader ?: return
            program.useProgram()
            GLES20.glViewport(viewportX, viewportY, viewportWidth, viewportHeight)

            vertices.position(0)
            GLES20.glEnableVertexAttribArray(positionLocation)
            GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, vertices)

            texCoords.position(0)
            GLES20.glEnableVertexAttribArray(texCoordLocation)
            GLES20.glVertexAttribPointer(texCoordLocation, 2, GLES20.GL_FLOAT, false, 0, texCoords)

            GLES20.glUniformMatrix4fv(matrixLocation, 1, false, texMatrix, 0)
            GLES20.glUniform2f(texelLocation, 1f / frameWidth.coerceAtLeast(1), 1f / frameHeight.coerceAtLeast(1))
            GLES20.glUniform1f(amountLocation, strength)
            GLES20.glUniform1i(filterLocation, filterMode)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES20.glUniform1i(textureLocation, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
            GLES20.glDisableVertexAttribArray(positionLocation)
            GLES20.glDisableVertexAttribArray(texCoordLocation)
            GlUtil.checkNoGLES2Error("GpuSoftFocusVideoProcessor.drawOes")
        }

        override fun drawRgb(
            textureId: Int,
            texMatrix: FloatArray,
            frameWidth: Int,
            frameHeight: Int,
            viewportX: Int,
            viewportY: Int,
            viewportWidth: Int,
            viewportHeight: Int,
        ) = fallback.drawRgb(textureId, texMatrix, frameWidth, frameHeight, viewportX, viewportY, viewportWidth, viewportHeight)

        override fun drawYuv(
            yuvTextures: IntArray,
            texMatrix: FloatArray,
            frameWidth: Int,
            frameHeight: Int,
            viewportX: Int,
            viewportY: Int,
            viewportWidth: Int,
            viewportHeight: Int,
        ) = fallback.drawYuv(yuvTextures, texMatrix, frameWidth, frameHeight, viewportX, viewportY, viewportWidth, viewportHeight)

        private fun ensureProgram() {
            if (shader != null) return
            val vertex = """
                attribute vec4 in_pos;
                attribute vec4 in_tc;
                uniform mat4 tex_mat;
                varying vec2 uv;
                void main() {
                    gl_Position = in_pos;
                    uv = (tex_mat * in_tc).xy;
                }
            """.trimIndent()
            val fragment = """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                varying vec2 uv;
                uniform samplerExternalOES camera;
                uniform vec2 texel;
                uniform float amount;
                uniform int filterMode;
                float luminance(vec3 c) {
                    return dot(c, vec3(0.299, 0.587, 0.114));
                }
                void main() {
                    vec4 center = texture2D(camera, uv);
                    float centerLum = luminance(center.rgb);
                    vec3 sum = center.rgb * 0.36;
                    float total = 0.36;

                    vec2 offsets[8];
                    offsets[0] = vec2(texel.x, 0.0);
                    offsets[1] = vec2(-texel.x, 0.0);
                    offsets[2] = vec2(0.0, texel.y);
                    offsets[3] = vec2(0.0, -texel.y);
                    offsets[4] = vec2(texel.x, texel.y);
                    offsets[5] = vec2(-texel.x, -texel.y);
                    offsets[6] = vec2(texel.x, -texel.y);
                    offsets[7] = vec2(-texel.x, texel.y);

                    for (int i = 0; i < 8; i++) {
                        vec3 sampleColor = texture2D(camera, uv + offsets[i]).rgb;
                        float difference = abs(luminance(sampleColor) - centerLum);
                        float edgeWeight = 1.0 - smoothstep(0.025, 0.16, difference);
                        float spatialWeight = (i < 4) ? 0.10 : 0.06;
                        float weight = spatialWeight * edgeWeight;
                        sum += sampleColor * weight;
                        total += weight;
                    }

                    vec3 smoothSkin = sum / max(total, 0.001);
                    // Keep eyes, eyebrows, lips and other strong edges sharper.
                    float skinLike = 1.0 - smoothstep(0.035, 0.20,
                        abs(centerLum - luminance(smoothSkin)));
                    float blendAmount = amount * 0.58 * mix(0.45, 1.0, skinLike);
                    vec3 color = mix(center.rgb, smoothSkin, blendAmount);

                    if (filterMode == 1) {
                        color.r *= 1.035;
                        color.g *= 1.012;
                        color.b *= 0.985;
                    } else if (filterMode == 2) {
                        color.r *= 0.985;
                        color.g *= 1.005;
                        color.b *= 1.025;
                    } else if (filterMode == 3) {
                        color.r *= 1.025;
                        color.g *= 0.995;
                        color.b *= 1.010;
                    }
                    gl_FragColor = vec4(clamp(color, 0.0, 1.0), center.a);
                }
            """.trimIndent()
            val compiled = GlShader(vertex, fragment)
            shader = compiled
            positionLocation = compiled.getAttribLocation("in_pos")
            texCoordLocation = compiled.getAttribLocation("in_tc")
            matrixLocation = compiled.getUniformLocation("tex_mat")
            textureLocation = compiled.getUniformLocation("camera")
            texelLocation = compiled.getUniformLocation("texel")
            amountLocation = compiled.getUniformLocation("amount")
            filterLocation = compiled.getUniformLocation("filterMode")
        }

        override fun release() {
            shader?.release()
            shader = null
            fallback.release()
        }

        private fun directBuffer(values: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(values.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(values); position(0) }
    }
}
