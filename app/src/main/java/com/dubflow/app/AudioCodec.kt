package com.dubflow.app

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import net.sourceforge.lame.mp3.Lame
import net.sourceforge.lame.mp3.MPEGMode
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteOrder

/** Streaming linear resampler for mono 16-bit PCM. Also used to speed lines up (inRate > outRate). */
class LinearResampler(inRate: Int, outRate: Int) {
    private val step = inRate.toDouble() / outRate.toDouble()
    private var pos = 0.0
    private var prev = 0

    fun process(input: ShortArray, n: Int): ShortArray {
        if (n <= 0) return ShortArray(0)
        val out = ShortArray(((n - pos) / step).toInt() + 2)
        var o = 0
        val limit = (n - 1).toDouble()
        while (pos < limit && o < out.size) {
            val i = Math.floor(pos).toInt()
            val frac = pos - i
            val a = if (i < 0) prev else input[i].toInt()
            val b = input[i + 1].toInt()
            out[o++] = (a + (b - a) * frac).toInt().toShort()
            pos += step
        }
        pos -= n
        prev = input[n - 1].toInt()
        return if (o == out.size) out else out.copyOf(o)
    }
}

/** Encodes mono 16-bit PCM to an AAC .m4a file. */
class AacFileWriter(out: File, private val sampleRate: Int, bitRate: Int) {
    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private var track = -1
    private var muxerStarted = false
    private var samplesIn = 0L
    private var closed = false
    private val info = MediaCodec.BufferInfo()

    init {
        out.parentFile?.mkdirs()
        out.delete()
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1)
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        c.start()
        codec = c
        muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    fun write(samples: ShortArray, count: Int) {
        var offset = 0
        while (offset < count) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                val buf = codec.getInputBuffer(idx)
                if (buf != null) {
                    buf.clear()
                    buf.order(ByteOrder.LITTLE_ENDIAN)
                    val n = minOf(count - offset, buf.capacity() / 2)
                    buf.asShortBuffer().put(samples, offset, n)
                    codec.queueInputBuffer(idx, 0, n * 2, samplesIn * 1_000_000L / sampleRate, 0)
                    samplesIn += n
                    offset += n
                }
            }
            drain(false)
        }
    }

    private fun drain(end: Boolean) {
        var idle = 0
        while (true) {
            val i = codec.dequeueOutputBuffer(info, if (end) 10_000L else 0L)
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!end) return
                idle++
                if (idle > 500) return
            } else if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.outputFormat)
                muxer.start()
                muxerStarted = true
            } else if (i >= 0) {
                val ob = codec.getOutputBuffer(i)
                val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (ob != null && info.size > 0 && muxerStarted && !isConfig) {
                    ob.position(info.offset)
                    ob.limit(info.offset + info.size)
                    muxer.writeSampleData(track, ob, info)
                }
                codec.releaseOutputBuffer(i, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
            }
        }
    }

    fun finish() {
        var queued = false
        var tries = 0
        while (!queued && tries < 500) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                codec.queueInputBuffer(idx, 0, 0, samplesIn * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                queued = true
            } else {
                drain(false)
                tries++
            }
        }
        drain(true)
        val ok = muxerStarted
        release()
        if (!ok) error("The audio encoder produced no output.")
    }

    fun abort() = release()

    private fun release() {
        if (closed) return
        closed = true
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { if (muxerStarted) muxer.stop() }
        runCatching { muxer.release() }
    }
}

/**
 * Encodes 16-bit PCM (mono or stereo) to a standard MP3 file using the bundled LAME encoder (pure Java, see
 * net.sourceforge.lame). MP3 plays in every player, unlike AAC-in-MP4 files written by MediaMuxer.
 * Input sample rates LAME does not support natively (e.g. 96 kHz) are resampled by LAME itself.
 */
class Mp3FileWriter(out: File, sampleRate: Int, private val channels: Int, bitRateKbps: Int) {
    private val lame = Lame()
    private val os: OutputStream
    private var closed = false
    private var left = FloatArray(0)
    private var right = FloatArray(0)

    init {
        out.parentFile?.mkdirs()
        out.delete()
        val f = lame.flags
        f.setInNumChannels(channels)
        f.setInSampleRate(sampleRate)
        f.setMode(if (channels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO)
        // MPEG-2 (below 32 kHz) tops out at 160 kbps.
        f.setBitRate(if (sampleRate < 32000) minOf(bitRateKbps, 160) else bitRateKbps)
        f.setQuality(Lame.QUALITY_MIDDLE)
        lame.id3.init(f)
        f.setWriteId3tagAutomatic(false)
        f.setFindReplayGain(false)
        val rc = lame.initParams()
        if (rc < 0) error("The MP3 encoder does not support this audio (code $rc).")
        os = BufferedOutputStream(FileOutputStream(out), 64 * 1024)
    }

    /** right may be the same array as left (or ignored) for mono. */
    fun write(l: ShortArray, r: ShortArray, count: Int) {
        if (count <= 0) return
        if (left.size < count) {
            left = FloatArray(count)
            right = FloatArray(count)
        }
        // LAME's float API expects samples scaled to the 32-bit range (16-bit value * 65536).
        for (i in 0 until count) left[i] = l[i] * 65536f
        if (channels > 1) for (i in 0 until count) right[i] = r[i] * 65536f
        val buf = ByteArray((count * 1.25 + 7200).toInt())
        val n = lame.encodeBuffer(left, if (channels > 1) right else left, count, buf)
        if (n < 0) error("The MP3 encoder failed (code $n).")
        if (n > 0) os.write(buf, 0, n)
    }

    fun finish() {
        val buf = ByteArray(8192)
        val n = lame.encodeFlush(buf)
        if (n > 0) os.write(buf, 0, n)
        os.flush()
        close()
    }

    fun abort() = close()

    private fun close() {
        if (closed) return
        closed = true
        runCatching { os.close() }
        runCatching { lame.close() }
    }
}
