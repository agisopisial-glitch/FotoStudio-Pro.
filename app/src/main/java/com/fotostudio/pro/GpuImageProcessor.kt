package com.fotostudio.pro

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Stage 2 GPU path: OpenGL ES 2.0 export pass. Any unsupported device/driver falls back to tiled CPU processing. */
internal object GpuImageProcessor {
    private const val VERTEX_SHADER = """
        attribute vec4 position;
        attribute vec2 inputTextureCoordinate;
        varying vec2 textureCoordinate;
        void main() {
            gl_Position = position;
            textureCoordinate = inputTextureCoordinate;
        }
    """

    private const val FRAGMENT_SHADER = """
        precision mediump float;
        varying vec2 textureCoordinate;
        uniform sampler2D inputImageTexture;
        uniform vec2 imageSize;
        uniform float exposure;
        uniform float brightness;
        uniform float contrast;
        uniform float saturation;
        uniform float temperature;
        uniform float tint;
        uniform float highlights;
        uniform float shadows;
        uniform float vignette;
        uniform float grain;
        uniform float sharpness;

        void main() {
            vec4 original = texture2D(inputImageTexture, textureCoordinate);
            vec3 rgb = original.rgb;
            float luminance = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
            float tone = shadows * clamp(1.0 - luminance * 2.0, 0.0, 1.0) * 0.55
                       + highlights * clamp((luminance - 0.5) * 2.0, 0.0, 1.0) * 0.55;
            float gain = exp2(exposure / 100.0);
            float contrastFactor = clamp(1.0 + contrast / 100.0, 0.0, 2.5);
            rgb = ((rgb * gain + vec3(brightness * 1.25 / 255.0 + tone)
                  - vec3(128.0 / 255.0)) * contrastFactor + vec3(128.0 / 255.0));

            float gray = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
            rgb.r = gray + (rgb.r - gray) * saturation + temperature * 0.42 / 255.0 + tint * 0.28 / 255.0;
            rgb.g = gray + (rgb.g - gray) * saturation - tint * 0.28 * 0.45 / 255.0;
            rgb.b = gray + (rgb.b - gray) * saturation - temperature * 0.42 / 255.0;

            if (vignette > 0.0) {
                float distanceFromCenter = distance(textureCoordinate, vec2(0.5)) / 0.70710678;
                float factor = max(0.0, 1.0 - vignette * pow(distanceFromCenter, 1.7) * 0.82);
                rgb *= factor;
            }
            if (grain > 0.0) {
                float noise = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
                rgb += vec3(noise * grain * 1.25 / 255.0);
            }
            if (sharpness > 0.0) {
                vec2 stepSize = vec2(1.0) / imageSize;
                vec3 neighbors =
                    texture2D(inputImageTexture, textureCoordinate + vec2(stepSize.x, 0.0)).rgb +
                    texture2D(inputImageTexture, textureCoordinate - vec2(stepSize.x, 0.0)).rgb +
                    texture2D(inputImageTexture, textureCoordinate + vec2(0.0, stepSize.y)).rgb +
                    texture2D(inputImageTexture, textureCoordinate - vec2(0.0, stepSize.y)).rgb;
                rgb += (rgb - neighbors * 0.25) * (sharpness / 100.0 * 1.35);
            }
            gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), original.a);
        }
    """

    fun tryProcess(input: Bitmap, params: JSONObject): Bitmap? {
        if (input.width < 2 || input.height < 2 || input.isRecycled) return null
        // Keep GL readback buffers bounded; large originals use the tiled CPU path.
        if (input.width.toLong() * input.height.toLong() > 4_000_000L) return null
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var context: EGLContext = EGL14.EGL_NO_CONTEXT
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        var program = 0
        var texture = 0
        var vertexShader = 0
        var fragmentShader = 0
        var eglInitialized = false
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return null
            val versions = IntArray(2)
            if (!EGL14.eglInitialize(display, versions, 0, versions, 1)) return null
            eglInitialized = true

            val configAttrs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, 4,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val configCount = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttrs, 0, configs, 0, 1, configCount, 0) || configCount[0] == 0) return null
            val config = configs[0] ?: return null
            val contextAttrs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttrs, 0)
            if (context == EGL14.EGL_NO_CONTEXT) return null

            val surfaceAttrs = intArrayOf(EGL14.EGL_WIDTH, input.width, EGL14.EGL_HEIGHT, input.height, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, config, surfaceAttrs, 0)
            if (surface == EGL14.EGL_NO_SURFACE) return null
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return null

            val maxTexture = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexture, 0)
            if (input.width > maxTexture[0] || input.height > maxTexture[0]) return null

            vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
            fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
            program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, vertexShader)
            GLES20.glAttachShader(program, fragmentShader)
            GLES20.glLinkProgram(program)
            val linked = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
            if (linked[0] == 0) return null
            GLES20.glUseProgram(program)

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            texture = textures[0]
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, input, 0)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "inputImageTexture"), 0)

            setFloat(program, "imageSize", input.width.toFloat(), input.height.toFloat())
            setFloat(program, "exposure", params.optDouble("exposure", 0.0).toFloat())
            setFloat(program, "brightness", params.optDouble("brightness", 0.0).toFloat())
            setFloat(program, "contrast", params.optDouble("contrast", 0.0).coerceIn(-100.0, 150.0).toFloat())
            setFloat(program, "saturation", params.optDouble("saturation", 0.0).coerceIn(-100.0, 150.0).toFloat())
            setFloat(program, "temperature", params.optDouble("temperature", 0.0).toFloat())
            setFloat(program, "tint", params.optDouble("tint", 0.0).toFloat())
            setFloat(program, "highlights", params.optDouble("highlights", 0.0).toFloat())
            setFloat(program, "shadows", params.optDouble("shadows", 0.0).toFloat())
            setFloat(program, "vignette", (params.optDouble("vignette", 0.0).coerceIn(0.0, 100.0) / 100.0).toFloat())
            setFloat(program, "grain", params.optDouble("grain", 0.0).coerceIn(0.0, 50.0).toFloat())
            setFloat(program, "sharpness", params.optDouble("sharpness", 0.0).coerceIn(0.0, 100.0).toFloat())

            val positions = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
            val coordinates = floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
            val positionBuffer = ByteBuffer.allocateDirect(positions.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            positionBuffer.put(positions).position(0)
            val coordinateBuffer = ByteBuffer.allocateDirect(coordinates.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            coordinateBuffer.put(coordinates).position(0)
            val positionLocation = GLES20.glGetAttribLocation(program, "position")
            val coordinateLocation = GLES20.glGetAttribLocation(program, "inputTextureCoordinate")
            GLES20.glEnableVertexAttribArray(positionLocation)
            GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, positionBuffer)
            GLES20.glEnableVertexAttribArray(coordinateLocation)
            GLES20.glVertexAttribPointer(coordinateLocation, 2, GLES20.GL_FLOAT, false, 0, coordinateBuffer)

            GLES20.glViewport(0, 0, input.width, input.height)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glFinish()
            if (GLES20.glGetError() != GLES20.GL_NO_ERROR) return null

            val buffer = ByteBuffer.allocateDirect(input.width * input.height * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, input.width, input.height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
            if (GLES20.glGetError() != GLES20.GL_NO_ERROR) return null
            val pixels = IntArray(input.width * input.height)
            for (y in 0 until input.height) {
                val glRow = input.height - 1 - y
                for (x in 0 until input.width) {
                    val offset = (glRow * input.width + x) * 4
                    val r = buffer.get(offset).toInt() and 255
                    val g = buffer.get(offset + 1).toInt() and 255
                    val b = buffer.get(offset + 2).toInt() and 255
                    val a = buffer.get(offset + 3).toInt() and 255
                    pixels[y * input.width + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            return Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888).also {
                it.setHasAlpha(input.hasAlpha())
                it.density = input.density
                it.setPixels(pixels, 0, input.width, 0, 0, input.width, input.height)
            }
        } catch (_: Throwable) {
            return null
        } finally {
            if (texture != 0) GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
            if (program != 0) GLES20.glDeleteProgram(program)
            if (vertexShader != 0) GLES20.glDeleteShader(vertexShader)
            if (fragmentShader != 0) GLES20.glDeleteShader(fragmentShader)
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                if (eglInitialized) EGL14.eglTerminate(display)
            }
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val message = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw IllegalStateException(message)
        }
        return shader
    }

    private fun setFloat(program: Int, name: String, value: Float) {
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, name), value)
    }

    private fun setFloat(program: Int, name: String, first: Float, second: Float) {
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program, name), first, second)
    }
}
