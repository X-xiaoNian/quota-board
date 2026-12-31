package com.glmquota.widget.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * 纯本地零依赖环境音合成器（基于 Android 原生 AudioTrack，无音频资源体积、无额外权限）：
 *  - 细雨（RAIN）：三阶粉红噪声 + 轻柔随机雨滴高频闪光；
 *  - 机房（SERVER）：低通布朗风噪 + 极轻柔 110Hz 暖机房共鸣；
 *  - 溪流（STREAM）：超低频 LFO 调制带通水流声；
 *  - 结束提示音（playDoneChime）：柔和双音风铃，不刺耳。
 * 全程可随时 stop()，调用方应绑定 ON_PAUSE 自动静音，杜绝后台耗电。
 */
object AmbientSoundEngine {

    private const val SAMPLE_RATE = 22_050

    @Volatile
    private var playingSound: AmbientSound = AmbientSound.OFF

    @Volatile
    private var stopFlag = false

    private var worker: Thread? = null

    @Synchronized
    fun setPlaying(sound: AmbientSound, active: Boolean) {
        val target = if (active) sound else AmbientSound.OFF
        if (target == playingSound && (target == AmbientSound.OFF || worker?.isAlive == true)) {
            return
        }
        stopInternal()
        if (target == AmbientSound.OFF) return

        playingSound = target
        stopFlag = false
        worker = Thread({
            runLoop(target)
        }, "qb-ambient-${target.id}").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        stopFlag = true
        playingSound = AmbientSound.OFF
        val t = worker
        worker = null
        if (t != null && t !== Thread.currentThread()) {
            runCatching { t.join(250L) }
        }
    }

    private fun runLoop(sound: AmbientSound) {
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(2048)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        val chunkSize = 1024
        val pcm = ShortArray(chunkSize)
        val rng = Random(System.nanoTime())

        // 滤波器状态
        var b0 = 0.0
        var b1 = 0.0
        var b2 = 0.0
        var brown = 0.0
        var lp = 0.0
        var phase = 0.0
        var lfoPhase = 0.0
        var fadeGain = 0.0

        try {
            track.play()
            while (!stopFlag) {
                for (i in 0 until chunkSize) {
                    val white = rng.nextDouble() * 2.0 - 1.0
                    fadeGain = (fadeGain + 0.00018).coerceAtMost(1.0)
                    val sample = when (sound) {
                        AmbientSound.RAIN -> {
                            b0 = 0.99765 * b0 + white * 0.0990460
                            b1 = 0.96300 * b1 + white * 0.2965164
                            b2 = 0.57000 * b2 + white * 1.0526913
                            val pink = (b0 + b1 + b2 + white * 0.1848) * 0.08
                            val drop = if (rng.nextInt(1400) == 0) white * 0.28 else 0.0
                            lp = lp * 0.65 + (pink + drop) * 0.35
                            lp * 0.42
                        }
                        AmbientSound.SERVER -> {
                            brown = (brown + white * 0.035).coerceIn(-1.0, 1.0) * 0.996
                            phase += 2.0 * PI * 110.0 / SAMPLE_RATE
                            if (phase > 2.0 * PI) phase -= 2.0 * PI
                            val hum = sin(phase) * 0.032 + sin(phase * 2.0) * 0.012
                            (brown * 0.36 + hum) * 0.55
                        }
                        AmbientSound.STREAM -> {
                            b0 = 0.992 * b0 + white * 0.12
                            b1 = 0.85 * b1 + white * 0.35
                            lfoPhase += 2.0 * PI * 0.18 / SAMPLE_RATE
                            if (lfoPhase > 2.0 * PI) lfoPhase -= 2.0 * PI
                            val swell = 0.65 + 0.35 * sin(lfoPhase)
                            lp = lp * 0.78 + (b0 + b1 * 0.35) * 0.22
                            lp * swell * 0.38
                        }
                        AmbientSound.OFF -> 0.0
                    }
                    val scaled = (sample * fadeGain * 32767.0).toInt().coerceIn(-32767, 32767)
                    pcm[i] = scaled.toShort()
                }
                val written = track.write(pcm, 0, chunkSize)
                if (written < 0) break
            }
        } catch (_: Throwable) {
            // 忽略音频通道被系统抢占或释放时的异常
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    /** 专注完成时播放轻柔双音风铃（C5 → G5），仅 0.75 秒。 */
    fun playDoneChime() {
        Thread({
            val totalSamples = (SAMPLE_RATE * 0.75).toInt()
            val pcm = ShortArray(totalSamples)
            val f1 = 523.25 // C5
            val f2 = 783.99 // G5
            val split = (SAMPLE_RATE * 0.22).toInt()
            for (i in 0 until totalSamples) {
                val t = i.toDouble() / SAMPLE_RATE
                val s1 = sin(2.0 * PI * f1 * t) * exp(-t * 6.5) * 0.32
                val s2 = if (i >= split) {
                    val t2 = (i - split).toDouble() / SAMPLE_RATE
                    sin(2.0 * PI * f2 * t2) * exp(-t2 * 5.2) * 0.34
                } else 0.0
                val attack = (i / 180.0).coerceAtMost(1.0)
                pcm[i] = ((s1 + s2) * attack * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
            }
            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            }.getOrNull() ?: return@Thread
            try {
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(820L)
            } catch (_: Throwable) {
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }, "qb-focus-chime").apply {
            isDaemon = true
            start()
        }
    }
}
