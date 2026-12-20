package com.lungsound.research.dsp

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLES31
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class GpuInfo(
    val renderer: String,
    val version: String,
    val maxWorkGroupInvocations: Int,
    val maxSharedMemoryBytes: Int,
)

data class RawGammatone(
    val energies: FloatArray,
    val renderer: String,
    val gpuMillis: Long,
)

/**
 * OpenGL ES 3.1 compute implementation of the frozen STFT + gammatone filterbank contract.
 *
 * One workgroup handles one 20 ms analysis frame. A 512-point radix-2 FFT runs in shared memory,
 * then 64 work items apply the precomputed 64 x 257 gammatone weights and write one energy per
 * (band, frame). The resulting band-major 64 x 999 matrix is normalized/resized on the CPU; all
 * expensive spectral work stays on the GPU.
 */
class GpuGammatoneExtractor {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "gammatone-gpu").apply { priority = Thread.NORM_PRIORITY }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private val closed = AtomicBoolean(false)
    private var engine: Engine? = null

    suspend fun probe(): GpuInfo = withContext(dispatcher) {
        check(!closed.get()) { "GPU extractor is closed" }
        ensureEngine().info
    }

    suspend fun extract(samples: FloatArray): RawGammatone = withContext(dispatcher) {
        check(!closed.get()) { "GPU extractor is closed" }
        require(samples.size == GammatoneSpec.SEGMENT_SAMPLES) {
            "Expected ${GammatoneSpec.SEGMENT_SAMPLES} samples, got ${samples.size}"
        }
        ensureEngine().extract(samples)
    }

    private fun ensureEngine(): Engine {
        var existing = engine
        if (existing == null) {
            existing = Engine()
            engine = existing
        }
        return existing
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            executor.execute {
                try {
                    engine?.release()
                    engine = null
                } finally {
                    executor.shutdown()
                }
            }
        } catch (_: Exception) {
            executor.shutdownNow()
        }
    }

    private class Engine {
        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var context: EGLContext = EGL14.EGL_NO_CONTEXT
        private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var program = 0
        private var audioBuffer = 0
        private var outputBuffer = 0
        private var filterTexture = 0
        private var uFrames = -1
        private var uWinLen = -1
        private var uHop = -1
        private var uAudioCount = -1
        private var uBandCount = -1
        private var uFilter = -1
        private var released = false
        val info: GpuInfo
        private val energies = FloatArray(GammatoneSpec.BAND_COUNT * GammatoneSpec.FRAME_COUNT)

        init {
            try {
                initEgl()
                val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "unknown"
                val version = GLES20.glGetString(GLES20.GL_VERSION) ?: "unknown"
                if (!version.contains("OpenGL ES 3.1") && !version.contains("OpenGL ES 3.2")) {
                    error("OpenGL ES 3.1/3.2 is required; device reported: $version")
                }
                val maxInvocationsArr = IntArray(1)
                GLES20.glGetIntegerv(
                    GLES31.GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS, maxInvocationsArr, 0,
                )
                val maxInvocations = maxInvocationsArr[0]
                if (maxInvocations < 128) {
                    error("GPU does not support 128 compute invocations per workgroup")
                }
                val maxSharedArr = IntArray(1)
                GLES20.glGetIntegerv(
                    GLES31.GL_MAX_COMPUTE_SHARED_MEMORY_SIZE, maxSharedArr, 0,
                )
                val maxShared = maxSharedArr[0]
                if (maxShared < 6 * 1024) error("GPU shared memory too small: $maxShared bytes")
                info = GpuInfo(renderer, version, maxInvocations, maxShared)
                buildProgram()
                buildBuffers()
                buildFilterTexture()
                checkGl("initialization")
                // Warm up shader/program once; excluded from reported extraction time.
                val warm = FloatArray(GammatoneSpec.SEGMENT_SAMPLES)
                dispatch(warm)
            } catch (t: Throwable) {
                try {
                    release()
                } catch (_: Throwable) {
                }
                throw t
            }
        }

        private fun initEgl() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) error("eglGetDisplay failed")
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                error("eglInitialize failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
            }
            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(4)
            val count = IntArray(1)
            if (!EGL14.eglChooseConfig(
                    display, configAttribs, 0, configs, 0, configs.size, count, 0,
                ) || count[0] == 0
            ) {
                error("No GLES3 EGLConfig found")
            }
            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                EGL_CONTEXT_MINOR_VERSION_KHR, 1,
                EGL14.EGL_NONE,
            )
            context = EGL14.eglCreateContext(
                display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0,
            )
            if (context == EGL14.EGL_NO_CONTEXT) {
                // Some drivers only accept the classic ES3 request; the GL version check below
                // still rejects a context without compute shader support.
                val fallbackAttribs = intArrayOf(
                    EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                    EGL14.EGL_NONE,
                )
                context = EGL14.eglCreateContext(
                    display, configs[0], EGL14.EGL_NO_CONTEXT, fallbackAttribs, 0,
                )
            }
            if (context == EGL14.EGL_NO_CONTEXT) {
                error("eglCreateContext failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
            }
            val surfaceAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE,
            )
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttribs, 0)
            if (surface == EGL14.EGL_NO_SURFACE) {
                error("eglCreatePbufferSurface failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                error("eglMakeCurrent failed: 0x${Integer.toHexString(EGL14.eglGetError())}")
            }
        }

        private fun buildProgram() {
            val shader = GLES31.glCreateShader(GLES31.GL_COMPUTE_SHADER)
            if (shader == 0) error("glCreateShader failed")
            GLES31.glShaderSource(shader, COMPUTE_SHADER)
            GLES31.glCompileShader(shader)
            val status = IntArray(1)
            GLES31.glGetShaderiv(shader, GLES31.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                val log = GLES31.glGetShaderInfoLog(shader)
                GLES31.glDeleteShader(shader)
                error("gammatone compute shader compilation failed: $log")
            }
            program = GLES31.glCreateProgram()
            GLES31.glAttachShader(program, shader)
            GLES31.glLinkProgram(program)
            GLES31.glGetProgramiv(program, GLES31.GL_LINK_STATUS, status, 0)
            GLES31.glDeleteShader(shader)
            if (status[0] == 0) {
                error("compute program link failed: ${GLES31.glGetProgramInfoLog(program)}")
            }
            uFrames = GLES31.glGetUniformLocation(program, "uFrames")
            uWinLen = GLES31.glGetUniformLocation(program, "uWinLen")
            uHop = GLES31.glGetUniformLocation(program, "uHop")
            uAudioCount = GLES31.glGetUniformLocation(program, "uAudioCount")
            uBandCount = GLES31.glGetUniformLocation(program, "uBandCount")
            uFilter = GLES31.glGetUniformLocation(program, "uFilter")
            if (listOf(uFrames, uWinLen, uHop, uAudioCount, uBandCount, uFilter).any { it < 0 }) {
                error("compute shader uniforms missing")
            }
        }

        private fun buildBuffers() {
            val ids = IntArray(2)
            GLES31.glGenBuffers(2, ids, 0)
            audioBuffer = ids[0]
            outputBuffer = ids[1]
            if (audioBuffer == 0 || outputBuffer == 0) error("glGenBuffers failed")
            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, audioBuffer)
            GLES31.glBufferData(
                GLES31.GL_SHADER_STORAGE_BUFFER,
                GammatoneSpec.SEGMENT_SAMPLES * 4,
                null,
                GLES31.GL_DYNAMIC_DRAW,
            )
            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, outputBuffer)
            GLES31.glBufferData(
                GLES31.GL_SHADER_STORAGE_BUFFER,
                energies.size * 4,
                null,
                GLES31.GL_DYNAMIC_DRAW,
            )
            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, 0)
        }

        private fun buildFilterTexture() {
            val ids = IntArray(1)
            GLES31.glGenTextures(1, ids, 0)
            filterTexture = ids[0]
            if (filterTexture == 0) error("glGenTextures failed")
            GLES31.glActiveTexture(GLES31.GL_TEXTURE0)
            GLES31.glBindTexture(GLES31.GL_TEXTURE_2D, filterTexture)
            GLES31.glTexParameteri(
                GLES31.GL_TEXTURE_2D, GLES31.GL_TEXTURE_MIN_FILTER, GLES31.GL_NEAREST,
            )
            GLES31.glTexParameteri(
                GLES31.GL_TEXTURE_2D, GLES31.GL_TEXTURE_MAG_FILTER, GLES31.GL_NEAREST,
            )
            GLES31.glTexParameteri(
                GLES31.GL_TEXTURE_2D, GLES31.GL_TEXTURE_WRAP_S, GLES31.GL_CLAMP_TO_EDGE,
            )
            GLES31.glTexParameteri(
                GLES31.GL_TEXTURE_2D, GLES31.GL_TEXTURE_WRAP_T, GLES31.GL_CLAMP_TO_EDGE,
            )
            val bank = GammatoneSpec.filterBank
            val data = ByteBuffer.allocateDirect(bank.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            data.put(bank).position(0)
            GLES31.glTexImage2D(
                GLES31.GL_TEXTURE_2D,
                0,
                GLES31.GL_R32F,
                GammatoneSpec.SPECTRUM_BINS,
                GammatoneSpec.BAND_COUNT,
                0,
                GLES31.GL_RED,
                GLES31.GL_FLOAT,
                data,
            )
            GLES31.glBindTexture(GLES31.GL_TEXTURE_2D, 0)
            checkGl("filter texture")
        }

        fun extract(samples: FloatArray): RawGammatone {
            check(!released) { "GPU engine released" }
            val start = System.nanoTime()
            dispatch(samples)
            val elapsed = (System.nanoTime() - start) / 1_000_000
            return RawGammatone(
                energies = energies.copyOf(),
                renderer = info.renderer,
                gpuMillis = elapsed,
            )
        }

        private fun dispatch(samples: FloatArray) {
            GLES31.glUseProgram(program)
            val data = ByteBuffer.allocateDirect(samples.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            data.put(samples).position(0)
            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, audioBuffer)
            GLES31.glBufferSubData(
                GLES31.GL_SHADER_STORAGE_BUFFER,
                0,
                samples.size * 4,
                data,
            )
            GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, audioBuffer)
            GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 1, outputBuffer)
            GLES31.glActiveTexture(GLES31.GL_TEXTURE0)
            GLES31.glBindTexture(GLES31.GL_TEXTURE_2D, filterTexture)
            GLES31.glUniform1i(uFilter, 0)
            GLES31.glUniform1i(uFrames, GammatoneSpec.FRAME_COUNT)
            GLES31.glUniform1i(uWinLen, GammatoneSpec.WINDOW_SAMPLES)
            GLES31.glUniform1i(uHop, GammatoneSpec.HOP_SAMPLES)
            GLES31.glUniform1i(uAudioCount, samples.size)
            GLES31.glUniform1i(uBandCount, GammatoneSpec.BAND_COUNT)
            GLES31.glDispatchCompute(GammatoneSpec.FRAME_COUNT, 1, 1)
            GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
            GLES31.glFinish()
            checkGl("compute dispatch")

            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, outputBuffer)
            val mapped = GLES31.glMapBufferRange(
                GLES31.GL_SHADER_STORAGE_BUFFER,
                0,
                energies.size * 4,
                GLES31.GL_MAP_READ_BIT,
            ) ?: error("glMapBufferRange failed")
            try {
                val buffer = mapped as ByteBuffer
                buffer.order(ByteOrder.nativeOrder())
                buffer.position(0).limit(energies.size * 4)
                buffer.asFloatBuffer().get(energies)
            } finally {
                GLES31.glUnmapBuffer(GLES31.GL_SHADER_STORAGE_BUFFER)
            }
            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, 0)
            GLES31.glBindTexture(GLES31.GL_TEXTURE_2D, 0)
            GLES31.glUseProgram(0)
            checkGl("readback")
        }

        private fun checkGl(where: String) {
            val error = GLES31.glGetError()
            if (error != GLES31.GL_NO_ERROR) {
                error("OpenGL error 0x${Integer.toHexString(error)} at $where")
            }
        }

        fun release() {
            if (released) return
            released = true
            try {
                if (program != 0) GLES31.glDeleteProgram(program)
                if (audioBuffer != 0 || outputBuffer != 0) {
                    GLES31.glDeleteBuffers(2, intArrayOf(audioBuffer, outputBuffer), 0)
                }
                if (filterTexture != 0) GLES31.glDeleteTextures(1, intArrayOf(filterTexture), 0)
            } catch (_: Throwable) {
            }
            program = 0
            audioBuffer = 0
            outputBuffer = 0
            filterTexture = 0
            try {
                EGL14.eglMakeCurrent(
                    display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT,
                )
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                if (display != EGL14.EGL_NO_DISPLAY) EGL14.eglTerminate(display)
            } catch (_: Throwable) {
            }
            surface = EGL14.EGL_NO_SURFACE
            context = EGL14.EGL_NO_CONTEXT
            display = EGL14.EGL_NO_DISPLAY
        }
    }

    companion object {
        private const val EGL_OPENGL_ES3_BIT = 0x0040
        private const val EGL_CONTEXT_MINOR_VERSION_KHR = 0x30FB

        private val COMPUTE_SHADER = """#version 310 es
precision highp float;
precision highp int;

layout(local_size_x = 128) in;

layout(std430, binding = 0) readonly buffer AudioBuf {
    float audioData[];
};
layout(std430, binding = 1) writeonly buffer OutBuf {
    float gammatone[];
};

uniform sampler2D uFilter;
uniform int uFrames;
uniform int uWinLen;
uniform int uHop;
uniform int uAudioCount;
uniform int uBandCount;

shared float sRe[512];
shared float sIm[512];
shared float sPow[257];

const float PI = 3.14159265358979323846;

void main() {
    uint tid = gl_LocalInvocationID.x;
    int frame = int(gl_WorkGroupID.x);
    int start = frame * uHop;

    for (int i = int(tid); i < 512; i += 128) {
        float v = 0.0;
        if (i < uWinLen) {
            int idx = start + i;
            if (idx < uAudioCount) {
                float w = 0.5 - 0.5 * cos(2.0 * PI * float(i) / float(uWinLen - 1));
                v = audioData[idx] * w;
            }
        }
        sRe[i] = v;
        sIm[i] = 0.0;
    }
    barrier();

    // Decimation-in-time FFT requires bit-reversed input ordering.
    for (int i = int(tid); i < 512; i += 128) {
        int v = i;
        int rev = 0;
        for (int b = 0; b < 9; b++) {
            rev = (rev << 1) | (v & 1);
            v >>= 1;
        }
        if (rev > i) {
            float tr = sRe[i];
            float ti = sIm[i];
            sRe[i] = sRe[rev];
            sIm[i] = sIm[rev];
            sRe[rev] = tr;
            sIm[rev] = ti;
        }
    }
    barrier();

    for (int stage = 1; stage <= 9; stage++) {
        int len = 1 << stage;
        int halfLen = len >> 1;
        for (int idx = int(tid); idx < 256; idx += 128) {
            int k = idx & (halfLen - 1);
            int group = idx / halfLen;
            int j = group * len + k;
            float angle = -2.0 * PI * float(k) / float(len);
            float wr = cos(angle);
            float wi = sin(angle);
            float ar = sRe[j];
            float ai = sIm[j];
            float br = sRe[j + halfLen];
            float bi = sIm[j + halfLen];
            float tr = wr * br - wi * bi;
            float ti = wr * bi + wi * br;
            sRe[j] = ar + tr;
            sIm[j] = ai + ti;
            sRe[j + halfLen] = ar - tr;
            sIm[j + halfLen] = ai - ti;
        }
        barrier();
    }

    for (int k = int(tid); k <= 256; k += 128) {
        sPow[k] = sRe[k] * sRe[k] + sIm[k] * sIm[k];
    }
    barrier();

    if (int(tid) < uBandCount) {
        int band = int(tid);
        float energy = 0.0;
        for (int k = 0; k <= 256; k++) {
            energy += sPow[k] * texelFetch(uFilter, ivec2(k, band), 0).r;
        }
        // Band-major output matches the CPU reference and FeatureImageFactory indexing.
        gammatone[band * uFrames + frame] = energy;
    }
}
"""
    }
}
