package pl.krykom.alarm

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Civil-defence style siren synthesised on the fly (no audio file needed): a "wail" that rises
 * and falls between ~600 and ~1450 Hz. The tone is slightly overdriven so it sounds harsh like a
 * real siren, not like a melodic alarm clock. Played on the alarm stream, looped until [stop].
 */
class Siren(private val attrs: AudioAttributes) {
    private var track: AudioTrack? = null

    /** One sweep period of the siren, built so the phase closes and the loop has no click. */
    private val pcm: ShortArray by lazy { buildWail(periodSec = 2.4, low = 600.0, high = 1450.0) }

    fun start() {
        stop()
        val t = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        t.write(pcm, 0, pcm.size)
        t.setLoopPoints(0, pcm.size, -1)
        t.play()
        track = t
    }

    fun stop() {
        track?.runCatching { stop(); release() }
        track = null
    }

    private fun buildWail(periodSec: Double, low: Double, high: Double): ShortArray {
        val n = (RATE * periodSec).toInt()
        // Instantaneous frequency of a smooth up-down sweep.
        val freq = DoubleArray(n) { i -> low + (high - low) * (0.5 - 0.5 * cos(2 * PI * i / n)) }
        // Scale so the total number of cycles is whole -> seamless loop.
        val cycles = freq.sum() / RATE
        val k = cycles.roundToInt() / cycles
        var phase = 0.0
        return ShortArray(n) { i ->
            phase += 2 * PI * freq[i] * k / RATE
            // Fundamental + odd harmonics, soft-clipped: the buzzy timbre of a mechanical siren.
            val s = sin(phase) + 0.35 * sin(3 * phase) + 0.2 * sin(5 * phase)
            (tanh(1.8 * s) * 0.95 * Short.MAX_VALUE).toInt().toShort()
        }
    }

    companion object { private const val RATE = 22050 }
}
