package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-asset procedural 16-bit PCM synthesizer using Android AudioTrack (MODE_STATIC).
 * All PlayStation-inspired console cues and retro arcade SFX are generated in memory on a
 * background coroutine at startup so interactions have crisp, low-latency audio feedback.
 */
class ConsoleSoundEngine {

    enum class SoundCue {
        COLD_BOOT_SYMPHONY,
        PROFILE_LOGIN_CHIME,
        NAV_FOCUS_TICK,
        CONFIRM_BELL,
        BACK_CANCEL,
        SYSTEM_NOTIFICATION,
        POTATO_ENGAGE,
        POTATO_DISENGAGE,
        ARCADE_LASER,
        ARCADE_EXPLOSION,
        ARCADE_PONG_HIT,
        ARCADE_SCORE
    }

    private val sampleRate = 44100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pcmCache = ConcurrentHashMap<SoundCue, ShortArray>()
    private val activeTracks = ConcurrentHashMap<SoundCue, AudioTrack>()

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var masterVolume: Float = 0.85f

    @Volatile
    var suspendedForPotatoGameplay: Boolean = false

    @Volatile
    private var initialized = false

    fun warmUpAsync(onReady: (() -> Unit)? = null) {
        if (initialized) {
            onReady?.invoke()
            return
        }
        scope.launch {
            try {
                pcmCache[SoundCue.COLD_BOOT_SYMPHONY] = synthesizeColdBootSymphony()
                pcmCache[SoundCue.PROFILE_LOGIN_CHIME] = synthesizeProfileLoginChime()
                pcmCache[SoundCue.NAV_FOCUS_TICK] = synthesizeNavTickWhoosh()
                pcmCache[SoundCue.CONFIRM_BELL] = synthesizeConfirmBell()
                pcmCache[SoundCue.BACK_CANCEL] = synthesizeBackCancel()
                pcmCache[SoundCue.SYSTEM_NOTIFICATION] = synthesizeSystemNotification()
                pcmCache[SoundCue.POTATO_ENGAGE] = synthesizePotatoSweep(engaging = true)
                pcmCache[SoundCue.POTATO_DISENGAGE] = synthesizePotatoSweep(engaging = false)
                pcmCache[SoundCue.ARCADE_LASER] = synthesizeArcadeLaser()
                pcmCache[SoundCue.ARCADE_EXPLOSION] = synthesizeArcadeExplosion()
                pcmCache[SoundCue.ARCADE_PONG_HIT] = synthesizePongHit()
                pcmCache[SoundCue.ARCADE_SCORE] = synthesizeArcadeScore()
                initialized = true
                onReady?.invoke()
            } catch (t: Throwable) {
                Log.w(TAG, "Audio synthesis init warning: ${t.message}")
            }
        }
    }

    fun play(cue: SoundCue, isGameplaySfx: Boolean = false) {
        if (!soundEnabled || masterVolume <= 0.01f) return
        if (suspendedForPotatoGameplay && !isGameplaySfx) return
        if (suspendedForPotatoGameplay && isGameplaySfx) return

        val samples = pcmCache[cue] ?: run {
            // Generate lightweight UI cues lazily if triggered before warmup finishes
            val generated = when (cue) {
                SoundCue.COLD_BOOT_SYMPHONY -> synthesizeColdBootSymphony()
                SoundCue.PROFILE_LOGIN_CHIME -> synthesizeProfileLoginChime()
                SoundCue.NAV_FOCUS_TICK -> synthesizeNavTickWhoosh()
                SoundCue.CONFIRM_BELL -> synthesizeConfirmBell()
                SoundCue.BACK_CANCEL -> synthesizeBackCancel()
                SoundCue.SYSTEM_NOTIFICATION -> synthesizeSystemNotification()
                SoundCue.POTATO_ENGAGE -> synthesizePotatoSweep(true)
                SoundCue.POTATO_DISENGAGE -> synthesizePotatoSweep(false)
                SoundCue.ARCADE_LASER -> synthesizeArcadeLaser()
                SoundCue.ARCADE_EXPLOSION -> synthesizeArcadeExplosion()
                SoundCue.ARCADE_PONG_HIT -> synthesizePongHit()
                SoundCue.ARCADE_SCORE -> synthesizeArcadeScore()
            }
            pcmCache[cue] = generated
            generated
        }

        scope.launch {
            playStaticBuffer(cue, samples)
        }
    }

    private fun playStaticBuffer(cue: SoundCue, pcm: ShortArray) {
        try {
            val byteSize = pcm.size * 2
            val previous = activeTracks.remove(cue)
            if (previous != null) {
                runCatching {
                    if (previous.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        previous.stop()
                    }
                    previous.release()
                }
            }

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(byteSize.coerceAtLeast(1024))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.write(pcm, 0, pcm.size)
                val vol = masterVolume.coerceIn(0f, 1f)
                track.setVolume(vol)
                activeTracks[cue] = track
                track.play()
            } else {
                track.release()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "AudioTrack playback skipped for $cue: ${t.message}")
        }
    }

    fun release() {
        activeTracks.values.forEach { track ->
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
                track.release()
            }
        }
        activeTracks.clear()
    }

    /**
     * Stage 1 Cold Boot Startup Symphony (2.3s):
     * - Deep warm sub-bass swell (65 Hz -> 130 Hz)
     * - Shimmering fifths ambient synth chord (C4 + G4 + D5 + B5)
     * - Sparkling crystalline arpeggio chime at emblem lock
     */
    private fun synthesizeColdBootSymphony(): ShortArray {
        val durationSec = 2.35
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        val chordFreqs = doubleArrayOf(261.63, 392.00, 587.33, 987.77) // C4, G4, D5, B5
        val arpNotes = doubleArrayOf(523.25, 783.99, 1174.66, 1567.98, 2093.00)
        val arpStarts = doubleArrayOf(1.12, 1.24, 1.36, 1.48, 1.62)

        var subPhase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val progress = t / durationSec

            // Sub-bass swell: 65 Hz -> 130 Hz
            val subFreq = 65.0 + 65.0 * (progress * progress)
            subPhase += 2.0 * PI * subFreq / sampleRate
            val subEnv = smoothEnvelope(t, attack = 0.35, hold = 1.15, release = 0.85, total = durationSec)
            val subSample = (sin(subPhase) + 0.25 * sin(subPhase * 2.0)) * subEnv * 0.36

            // Ambient fifths synth chord with subtle chorus detune
            val chordEnv = smoothEnvelope(t, attack = 0.55, hold = 0.90, release = 0.90, total = durationSec)
            var chordSum = 0.0
            for (idx in chordFreqs.indices) {
                val f = chordFreqs[idx]
                val detune = 1.0 + 0.0025 * sin(2.0 * PI * 0.45 * t + idx)
                val weight = 0.17 / (1.0 + idx * 0.22)
                chordSum += sin(2.0 * PI * f * detune * t) * weight
                chordSum += sin(2.0 * PI * f * 2.0 * t) * (weight * 0.16)
            }
            val chordSample = chordSum * chordEnv

            // Crystalline arpeggio lock-in shimmer
            var arpSample = 0.0
            for (n in arpNotes.indices) {
                val dt = t - arpStarts[n]
                if (dt > 0.0) {
                    val env = exp(-dt * 4.8) * (1.0 - exp(-dt * 120.0))
                    arpSample += (sin(2.0 * PI * arpNotes[n] * dt) + 0.35 * sin(2.0 * PI * arpNotes[n] * 2.0 * dt)) * env * 0.15
                }
            }

            buf[i] = subSample + chordSample + arpSample
        }

        // Subtle reverb tail tap
        applySimpleReverb(buf, delayMs = 78, decay = 0.28)
        return toPcm16(buf, gain = 0.88)
    }

    /**
     * Stage 3 Profile Login Chime: Ascending glassy triad (E5 -> G#5 -> B5 -> E6) with reverb tail.
     */
    private fun synthesizeProfileLoginChime(): ShortArray {
        val durationSec = 1.25
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        val notes = doubleArrayOf(659.25, 830.61, 987.77, 1318.51)
        val starts = doubleArrayOf(0.0, 0.10, 0.20, 0.31)

        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            var sample = 0.0
            for (n in notes.indices) {
                val dt = t - starts[n]
                if (dt >= 0.0) {
                    val env = exp(-dt * 4.2) * (1.0 - exp(-dt * 180.0))
                    sample += (sin(2.0 * PI * notes[n] * dt) + 0.3 * sin(2.0 * PI * notes[n] * 2.0 * dt)) * env * 0.24
                }
            }
            buf[i] = sample
        }
        applySimpleReverb(buf, delayMs = 62, decay = 0.32)
        return toPcm16(buf, gain = 0.85)
    }

    /**
     * Tile Focus / D-Pad Navigation: Crisp 180ms filtered sine + subtle noise transient ("tick-whoosh").
     */
    private fun synthesizeNavTickWhoosh(): ShortArray {
        val durationSec = 0.18
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        val rng = Random(42)
        var lpNoise = 0.0

        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val freq = 420.0 + 340.0 * exp(-t * 36.0)
            val toneEnv = exp(-t * 28.0) * (1.0 - exp(-t * 420.0))
            val tone = (sin(2.0 * PI * freq * t) + 0.22 * sin(2.0 * PI * freq * 1.5 * t)) * toneEnv * 0.52

            val white = rng.nextDouble(-1.0, 1.0)
            lpNoise = lpNoise * 0.82 + white * 0.18
            val whooshEnv = exp(-t * 19.0) * (1.0 - exp(-t * 95.0))
            val noise = lpNoise * whooshEnv * 0.18

            buf[i] = tone + noise
        }
        return toPcm16(buf, gain = 0.72)
    }

    /**
     * Confirm / Launch Game (Cross / A): Rich dual-harmonic glassy bell (880 Hz + 1320 Hz).
     */
    private fun synthesizeConfirmBell(): ShortArray {
        val durationSec = 0.48
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val env = exp(-t * 8.5) * (1.0 - exp(-t * 320.0))
            val shimmer = sin(2.0 * PI * 880.0 * t) * 0.55 +
                sin(2.0 * PI * 1320.0 * t) * 0.35 +
                sin(2.0 * PI * 2640.0 * t) * 0.14 * exp(-t * 14.0)
            buf[i] = shimmer * env
        }
        applySimpleReverb(buf, delayMs = 34, decay = 0.22)
        return toPcm16(buf, gain = 0.82)
    }

    /**
     * Back / Cancel (Circle / B): Smooth descending two-note soft chime (520 Hz -> 340 Hz).
     */
    private fun synthesizeBackCancel(): ShortArray {
        val durationSec = 0.34
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            var s = 0.0
            val env1 = exp(-t * 16.0) * (1.0 - exp(-t * 280.0))
            s += sin(2.0 * PI * 520.0 * t) * env1 * 0.42
            val dt2 = t - 0.075
            if (dt2 > 0.0) {
                val env2 = exp(-dt2 * 12.0) * (1.0 - exp(-dt2 * 260.0))
                s += (sin(2.0 * PI * 340.0 * dt2) + 0.18 * sin(2.0 * PI * 680.0 * dt2)) * env2 * 0.48
            }
            buf[i] = s
        }
        return toPcm16(buf, gain = 0.78)
    }

    /**
     * System Notification Pop (Trophy / S!pad Connected / USB Mounted): Bright double-ping (1046 Hz -> 1568 Hz).
     */
    private fun synthesizeSystemNotification(): ShortArray {
        val durationSec = 0.62
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            var s = 0.0
            val env1 = exp(-t * 11.0) * (1.0 - exp(-t * 360.0))
            s += (sin(2.0 * PI * 1046.5 * t) + 0.25 * sin(2.0 * PI * 2093.0 * t)) * env1 * 0.42
            val dt2 = t - 0.115
            if (dt2 > 0.0) {
                val env2 = exp(-dt2 * 7.2) * (1.0 - exp(-dt2 * 360.0))
                s += (sin(2.0 * PI * 1567.98 * dt2) + 0.28 * sin(2.0 * PI * 3135.96 * dt2)) * env2 * 0.52
            }
            buf[i] = s
        }
        applySimpleReverb(buf, delayMs = 42, decay = 0.25)
        return toPcm16(buf, gain = 0.84)
    }

    /**
     * Potato Mode Toggle Sound: Tactile turbo-engage / power-down synth sweep.
     */
    private fun synthesizePotatoSweep(engaging: Boolean): ShortArray {
        val durationSec = 0.42
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val p = t / durationSec
            val freq = if (engaging) 220.0 + 980.0 * (p * p) else 940.0 - 720.0 * p
            phase += 2.0 * PI * freq / sampleRate
            val env = smoothEnvelope(t, attack = 0.02, hold = 0.18, release = 0.22, total = durationSec)
            val squareBlend = if (sin(phase) >= 0) 0.16 else -0.16
            buf[i] = (sin(phase) * 0.65 + squareBlend) * env
        }
        return toPcm16(buf, gain = 0.78)
    }

    private fun synthesizeArcadeLaser(): ShortArray {
        val durationSec = 0.13
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val freq = 1480.0 * exp(-t * 14.0) + 210.0
            phase += 2.0 * PI * freq / sampleRate
            val env = exp(-t * 18.0)
            buf[i] = sin(phase) * env * 0.55
        }
        return toPcm16(buf, gain = 0.70)
    }

    private fun synthesizeArcadeExplosion(): ShortArray {
        val durationSec = 0.28
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        val rng = Random(99)
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            lp = lp * 0.86 + rng.nextDouble(-1.0, 1.0) * 0.14
            val rumble = sin(2.0 * PI * (95.0 - 45.0 * (t / durationSec)) * t) * 0.45
            val env = exp(-t * 9.5)
            buf[i] = (lp * 0.75 + rumble) * env
        }
        return toPcm16(buf, gain = 0.78)
    }

    private fun synthesizePongHit(): ShortArray {
        val durationSec = 0.09
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val env = exp(-t * 32.0)
            buf[i] = (sin(2.0 * PI * 740.0 * t) + 0.3 * sin(2.0 * PI * 1480.0 * t)) * env * 0.55
        }
        return toPcm16(buf, gain = 0.74)
    }

    private fun synthesizeArcadeScore(): ShortArray {
        val durationSec = 0.30
        val count = (sampleRate * durationSec).toInt()
        val buf = DoubleArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val f = if (t < 0.12) 660.0 else 990.0
            val env = exp(-t * 8.0)
            buf[i] = sin(2.0 * PI * f * t) * env * 0.55
        }
        return toPcm16(buf, gain = 0.78)
    }

    private fun smoothEnvelope(t: Double, attack: Double, hold: Double, release: Double, total: Double): Double {
        return when {
            t < attack -> (t / attack).coerceIn(0.0, 1.0)
            t < attack + hold -> 1.0
            else -> (1.0 - (t - attack - hold) / release.coerceAtLeast(0.001)).coerceIn(0.0, 1.0)
        }.coerceIn(0.0, if (t <= total) 1.0 else 0.0)
    }

    private fun applySimpleReverb(buf: DoubleArray, delayMs: Int, decay: Double) {
        val delaySamples = (sampleRate * delayMs / 1000).coerceIn(1, buf.size - 1)
        for (i in delaySamples until buf.size) {
            buf[i] += buf[i - delaySamples] * decay
        }
    }

    private fun toPcm16(buf: DoubleArray, gain: Double): ShortArray {
        var peak = 0.0001
        for (v in buf) {
            val a = kotlin.math.abs(v)
            if (a > peak) peak = a
        }
        val norm = if (peak > 1.0) 1.0 / peak else 1.0
        val out = ShortArray(buf.size)
        for (i in buf.indices) {
            val scaled = (buf[i] * norm * gain).coerceIn(-1.0, 1.0)
            out[i] = (scaled * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    companion object {
        private const val TAG = "ConsoleSoundEngine"
    }
}
