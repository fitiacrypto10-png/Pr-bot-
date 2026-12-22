package com.example.ui.components

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean

private const val VERTEX_SHADER_GLSL = """
    attribute vec2 aPosition;
    varying vec2 vUv;
    void main() {
        vUv = aPosition * 0.5 + 0.5;
        gl_Position = vec4(aPosition, 0.0, 1.0);
    }
"""

/**
 * Exact GLSL ES 2.0 port of the Android 13+ AGSL Liquid Glass shader so Android 10, 11, and 12
 * devices get the identical real-time optical shader effect:
 * - Convex droplet SDF normal field
 * - Snell-inspired bevel refraction band
 * - Animated chromatic RGB dispersion fringe
 * - Fresnel grazing-angle edge reflection
 * - Velocity-reactive directional specular glare streak + caustic inner bounce
 */
private const val FRAGMENT_SHADER_GLSL = """
    #ifdef GL_FRAGMENT_PRECISION_HIGH
    precision highp float;
    #else
    precision mediump float;
    #endif

    varying vec2 vUv;
    uniform vec2 uResolution;
    uniform float uTime;
    uniform vec2 uLightDir;
    uniform vec4 uAccentColor;
    uniform float uPulse;
    uniform float uActive;

    void main() {
        // Flip Y so top-left matches Compose / AGSL coordinate space
        vec2 fragCoord = vec2(vUv.x, 1.0 - vUv.y) * uResolution;
        vec2 center = uResolution * 0.5;
        float radius = min(uResolution.x, uResolution.y) * 0.455;
        vec2 p = fragCoord - center;
        float dist = length(p);

        // Soft ambient drop shadow below droplet
        float shadowDist = length(p - vec2(0.0, radius * 0.14));
        float shadowMask = smoothstep(radius * 1.18, radius * 0.65, shadowDist);
        float shadowAlpha = shadowMask * (0.28 + 0.08 * uPulse);

        if (dist > radius) {
            float glowBand = exp(-max(dist - radius, 0.0) / max(radius * 0.14, 0.001));
            float glowAlpha = glowBand * (0.18 + 0.22 * uActive + 0.10 * uPulse);
            vec3 glowCol = mix(uAccentColor.rgb, vec3(0.45, 0.85, 1.0), 0.25) * glowAlpha;
            gl_FragColor = vec4(glowCol, clamp(shadowAlpha + glowAlpha, 0.0, 0.65));
            return;
        }

        // Convex droplet surface normal
        vec2 np = p / max(radius, 0.001);
        float npLen = length(np);
        float nz = sqrt(max(1.0 - dot(np, np), 0.0));
        vec3 normal = normalize(vec3(np.x, np.y, max(nz, 0.0001)));
        vec3 viewDir = vec3(0.0, 0.0, 1.0);

        // Fresnel grazing-angle reflection term
        float ndotv = clamp(dot(normal, viewDir), 0.0, 1.0);
        float fresnel = pow(max(1.0 - ndotv, 0.0001), 2.75);

        // Curved glass bevel refraction band
        float rimBand = smoothstep(0.50, 0.99, npLen);
        float angle = atan(np.y, np.x) + uTime * 0.35;

        // Chromatic RGB dispersion (prismatic wavelength fringing along bevel)
        float dispR = smoothstep(0.68, 0.985, length(np + normal.xy * 0.055));
        float dispG = smoothstep(0.70, 0.985, npLen);
        float dispB = smoothstep(0.68, 0.985, length(np - normal.xy * 0.055));

        vec3 prism = vec3(
            0.55 + 0.45 * cos(angle + 0.0),
            0.60 + 0.40 * cos(angle + 2.09),
            0.70 + 0.30 * cos(angle + 4.19)
        );
        vec3 chromaticRim = vec3(dispR, dispG, dispB) * prism * (0.48 + 0.22 * fresnel);

        // Primary directional specular glare (tilts smoothly with drag velocity)
        vec3 lightDir1 = normalize(vec3(uLightDir.x, uLightDir.y, 0.78));
        vec3 halfVec1 = normalize(lightDir1 + viewDir);
        float specSharp = pow(max(dot(normal, halfVec1), 0.0001), 46.0);
        float specSoft = pow(max(dot(normal, halfVec1), 0.0001), 9.0) * 0.42;

        // Secondary opposite caustic bounce glow
        vec3 lightDir2 = normalize(vec3(-uLightDir.x * 0.9, -uLightDir.y * 0.85, 0.48));
        float caustic = pow(max(dot(normal, normalize(lightDir2 + viewDir)), 0.0001), 6.0);

        // Crystal-clear translucent Liquid Glass body (matches iOS / Android 13+ clarity)
        vec3 baseTint = mix(vec3(0.74, 0.88, 1.0), uAccentColor.rgb, 0.34 + 0.20 * uActive);
        float internalDepth = smoothstep(0.95, 0.05, npLen);
        vec3 glassCol = mix(baseTint * 0.42, vec3(0.08, 0.14, 0.24), internalDepth * 0.58);

        glassCol += chromaticRim * 0.72;
        glassCol += uAccentColor.rgb * caustic * (0.48 + 0.26 * uPulse);
        glassCol += vec3(1.0, 1.0, 1.0) * (specSharp * 0.98 + specSoft * 1.15);
        glassCol += vec3(0.92, 0.97, 1.0) * fresnel * 0.78;

        // Crisp specular hairline edge right inside boundary
        float edgeHairline = smoothstep(0.905, 0.972, npLen) * (1.0 - smoothstep(0.972, 1.0, npLen));
        glassCol += vec3(1.0, 1.0, 1.0) * edgeHairline * 0.72;

        // Crystal-clear center (~0.30 alpha) rising cleanly to luminous Fresnel bevel rim (~0.88)
        float edgeAA = smoothstep(1.0, 0.962, npLen);
        float alpha = (0.30 + 0.46 * fresnel + 0.24 * specSharp + 0.12 * rimBand) * edgeAA;
        gl_FragColor = vec4(clamp(glassCol, 0.0, 1.0) * alpha, clamp(alpha, 0.0, 0.94));
    }
"""

@Composable
fun OpenGlLiquidGlassSphere(
    accentColor: Color,
    isActive: Boolean,
    lightOffsetX: Float,
    lightOffsetY: Float,
    modifier: Modifier = Modifier,
) {
    val viewRef = remember { mutableStateOf<LiquidGlassTextureView?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            viewRef.value?.stopRenderer()
            viewRef.value = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            LiquidGlassTextureView(context).also { view ->
                view.updateUniforms(
                    r = accentColor.red,
                    g = accentColor.green,
                    b = accentColor.blue,
                    a = accentColor.alpha,
                    lightX = lightOffsetX,
                    lightY = lightOffsetY,
                    active = isActive,
                )
                viewRef.value = view
            }
        },
        update = { view ->
            viewRef.value = view
            view.updateUniforms(
                r = accentColor.red,
                g = accentColor.green,
                b = accentColor.blue,
                a = accentColor.alpha,
                lightX = lightOffsetX,
                lightY = lightOffsetY,
                active = isActive,
            )
        },
    )
}

/**
 * Translucent TextureView backed by a tiny dedicated OpenGL ES 2.0 renderer.
 * Unlike GLSurfaceView, TextureView participates cleanly in Compose dragging, scaling,
 * squash-and-stretch, and overlaying above WebViews with zero z-order glitches.
 */
private class LiquidGlassTextureView(context: Context) : TextureView(context),
    TextureView.SurfaceTextureListener {

    @Volatile private var accentR = 0.23f
    @Volatile private var accentG = 0.51f
    @Volatile private var accentB = 0.96f
    @Volatile private var accentA = 1.0f
    @Volatile private var lightX = -0.52f
    @Volatile private var lightY = -0.64f
    @Volatile private var activeFlag = 0f

    private var renderThread: RenderThread? = null
    private val renderLock = Object()
    @Volatile private var needsFrame = true

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun updateUniforms(
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        lightX: Float,
        lightY: Float,
        active: Boolean,
    ) {
        val nextActive = if (active) 1f else 0f
        val changed = accentR != r || accentG != g || accentB != b || accentA != a ||
            this.lightX != lightX || this.lightY != lightY || activeFlag != nextActive
        if (!changed) return
        accentR = r
        accentG = g
        accentB = b
        accentA = a
        this.lightX = lightX
        this.lightY = lightY
        activeFlag = nextActive
        requestFrame()
    }

    private fun requestFrame() {
        synchronized(renderLock) {
            needsFrame = true
            renderLock.notifyAll()
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        stopRenderer()
        needsFrame = true
        renderThread = RenderThread(surface, width, height).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderThread?.updateSize(width, height)
        requestFrame()
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stopRenderer()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    fun stopRenderer() {
        val t = renderThread
        renderThread = null
        t?.shutdown()
    }

    private inner class RenderThread(
        private val surfaceTexture: SurfaceTexture,
        @Volatile private var viewportWidth: Int,
        @Volatile private var viewportHeight: Int,
    ) : Thread("LiquidGlassGL") {

        private val running = AtomicBoolean(true)

        fun updateSize(w: Int, h: Int) {
            viewportWidth = w
            viewportHeight = h
        }

        fun shutdown() {
            running.set(false)
            synchronized(renderLock) {
                renderLock.notifyAll()
            }
            try {
                join(300)
            } catch (_: InterruptedException) {
                // Safe exit
            }
        }

        override fun run() {
            var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
            var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
            var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
            var program = 0

            try {
                eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                if (eglDisplay == EGL14.EGL_NO_DISPLAY) return

                val version = IntArray(2)
                if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return

                val configAttribs = intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_NONE,
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val numConfigs = IntArray(1)
                EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
                val eglConfig = configs[0] ?: return

                val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
                if (eglContext == EGL14.EGL_NO_CONTEXT) return

                val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
                eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surfaceTexture, surfaceAttribs, 0)
                if (eglSurface == EGL14.EGL_NO_SURFACE) return

                if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return

                program = buildProgram(VERTEX_SHADER_GLSL, FRAGMENT_SHADER_GLSL)
                if (program == 0) return

                val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
                val uRes = GLES20.glGetUniformLocation(program, "uResolution")
                val uTime = GLES20.glGetUniformLocation(program, "uTime")
                val uLight = GLES20.glGetUniformLocation(program, "uLightDir")
                val uAccent = GLES20.glGetUniformLocation(program, "uAccentColor")
                val uPulse = GLES20.glGetUniformLocation(program, "uPulse")
                val uActive = GLES20.glGetUniformLocation(program, "uActive")

                val quadCoords = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
                val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(quadCoords.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
                    .apply {
                        put(quadCoords)
                        position(0)
                    }

                GLES20.glDisable(GLES20.GL_DEPTH_TEST)
                GLES20.glDisable(GLES20.GL_CULL_FACE)
                GLES20.glDisable(GLES20.GL_BLEND)

                val startNs = System.nanoTime()

                while (running.get()) {
                    val isCurrentlyActive = activeFlag > 0.5f
                    if (!isCurrentlyActive) {
                        synchronized(renderLock) {
                            while (running.get() && activeFlag <= 0.5f && !needsFrame) {
                                renderLock.wait(1000L)
                            }
                            needsFrame = false
                        }
                        if (!running.get()) break
                    } else {
                        needsFrame = false
                    }

                    val w = viewportWidth.coerceAtLeast(1)
                    val h = viewportHeight.coerceAtLeast(1)
                    val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).toFloat()
                    val cycleTime = (elapsedSec % 18f)
                    val pulseSpeed = if (activeFlag > 0.5f) 2.2f else 0f
                    val pulse = if (activeFlag > 0.5f) 0.5f + 0.5f * kotlin.math.sin(elapsedSec * pulseSpeed) else 0.35f

                    GLES20.glViewport(0, 0, w, h)
                    GLES20.glClearColor(0f, 0f, 0f, 0f)
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                    GLES20.glUseProgram(program)
                    GLES20.glEnableVertexAttribArray(posLoc)
                    GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

                    GLES20.glUniform2f(uRes, w.toFloat(), h.toFloat())
                    GLES20.glUniform1f(uTime, cycleTime)
                    GLES20.glUniform2f(uLight, lightX, lightY)
                    GLES20.glUniform4f(uAccent, accentR, accentG, accentB, accentA)
                    GLES20.glUniform1f(uPulse, pulse)
                    GLES20.glUniform1f(uActive, activeFlag)

                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                    EGL14.eglSwapBuffers(eglDisplay, eglSurface)

                    if (activeFlag > 0.5f) {
                        sleep(42L)
                    }
                }
            } catch (_: Exception) {
                // Fail gracefully without crashing UI
            } finally {
                if (program != 0) GLES20.glDeleteProgram(program)
                if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                    EGL14.eglTerminate(eglDisplay)
                }
            }
        }

        private fun compileShader(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            if (shader == 0) return 0
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                GLES20.glDeleteShader(shader)
                return 0
            }
            return shader
        }

        private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
            if (vs == 0 || fs == 0) {
                if (vs != 0) GLES20.glDeleteShader(vs)
                if (fs != 0) GLES20.glDeleteShader(fs)
                return 0
            }
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            val linkStatus = IntArray(1)
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            if (linkStatus[0] == 0) {
                GLES20.glDeleteProgram(prog)
                return 0
            }
            return prog
        }
    }
}
