package com.dubflow.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Android-native media operations. Every long operation reports progress (0..1) and can be cancelled. */
object MediaPipeline {
    private const val AAC = "audio/mp4a-latm"

    // ---------- file info / import ----------

    fun displayName(context: Context, uri: Uri): String {
        var name: String? = null
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) name = c.getString(0)
            }
        }
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "video"
    }

    fun querySize(context: Context, uri: Uri): Long {
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) size = c.getLong(0)
            }
        }
        return size
    }

    fun copyToLocal(
        context: Context, src: Uri, dest: File, totalBytes: Long,
        onProgress: (Float?) -> Unit, cancelled: () -> Boolean
    ) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        try {
            val input = context.contentResolver.openInputStream(src) ?: error("Cannot open the selected file.")
            input.use { ins ->
                tmp.outputStream().use { outs ->
                    val buf = ByteArray(256 * 1024)
                    var copied = 0L
                    var lastReport = 0L
                    while (true) {
                        if (cancelled()) throw CancelledException()
                        val n = ins.read(buf)
                        if (n < 0) break
                        outs.write(buf, 0, n)
                        copied += n
                        if (copied - lastReport >= 512 * 1024) {
                            lastReport = copied
                            onProgress(if (totalBytes > 0) (copied.toFloat() / totalBytes).coerceIn(0f, 1f) else null)
                        }
                    }
                }
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) error("Could not finalize the imported file.")
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    fun probe(context: Context, file: File, displayName: String): VideoInfo {
        val uri = Uri.fromFile(file)
        var duration = 0L
        var w = 0
        var h = 0
        var rot = 0
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } finally {
            runCatching { r.release() }
        }
        var videoMime = ""
        var audioMime = ""
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            for (i in 0 until ex.trackCount) {
                val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("video/") && videoMime.isEmpty()) videoMime = m
                if (m.startsWith("audio/") && audioMime.isEmpty()) audioMime = m
            }
        } finally {
            runCatching { ex.release() }
        }
        if (videoMime.isEmpty() && audioMime.isEmpty()) error("No video or audio track found. Android may not support this file format.")
        return VideoInfo(file, displayName, file.length(), duration, w, h, rot, videoMime, audioMime)
    }

    fun thumbnail(context: Context, file: File): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, Uri.fromFile(file))
            val bmp = r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: r.getFrameAtTime(0L)
            if (bmp == null) null
            else if (bmp.width > 720) {
                Bitmap.createScaledBitmap(bmp, 720, (bmp.height * 720f / bmp.width).toInt().coerceAtLeast(1), true)
            } else bmp
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    // ---------- helpers ----------

    private fun findTrack(ex: MediaExtractor, prefix: String): Int {
        for (i in 0 until ex.trackCount) {
            val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
            if (m != null && m.startsWith(prefix)) return i
        }
        return -1
    }

    private fun durationUs(f: MediaFormat): Long =
        runCatching { if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L }.getOrDefault(0L)

    private fun bufferFor(f: MediaFormat): Int {
        val declared = runCatching { if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0 }.getOrDefault(0)
        return maxOf(declared, 4 * 1024 * 1024).coerceAtMost(24 * 1024 * 1024)
    }

    private fun audioMime(context: Context, uri: Uri): String? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(context, uri, null)
            val i = findTrack(ex, "audio/")
            if (i < 0) null else ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
        } finally {
            runCatching { ex.release() }
        }
    }

    private fun copySamples(
        ex: MediaExtractor, muxer: MediaMuxer, outTrack: Int, bufferSize: Int, durationUs: Long, maxUs: Long,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ) {
        val buffer = ByteBuffer.allocate(bufferSize)
        val info = MediaCodec.BufferInfo()
        var lastReport = -1_000_000L
        while (true) {
            if (cancelled()) throw CancelledException()
            buffer.clear()
            val size = ex.readSampleData(buffer, 0)
            if (size < 0) break
            val t = ex.sampleTime
            if (t < 0) break
            if (maxUs > 0 && t > maxUs) break
            info.set(0, size, t, ex.sampleFlags)
            muxer.writeSampleData(outTrack, buffer, info)
            if (durationUs > 0 && t - lastReport > 250_000L) {
                lastReport = t
                onProgress((t.toFloat() / durationUs).coerceIn(0f, 1f))
            }
            ex.advance()
        }
        onProgress(1f)
    }

    private fun interleave(
        vex: MediaExtractor, vTrack: Int, vBufSize: Int,
        aex: MediaExtractor?, aTrack: Int, aBufSize: Int, audioMaxUs: Long,
        muxer: MediaMuxer, durationUs: Long,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ) {
        val vBuf = ByteBuffer.allocate(vBufSize)
        val aBuf = ByteBuffer.allocate(maxOf(aBufSize, 1))
        val info = MediaCodec.BufferInfo()
        var vTime = vex.sampleTime
        var aTime = if (aex != null && aTrack >= 0) aex.sampleTime else -1L
        var lastReport = -1_000_000L
        while (vTime >= 0 || aTime >= 0) {
            if (cancelled()) throw CancelledException()
            val takeAudio = aex != null && aTime >= 0 && (vTime < 0 || aTime <= vTime)
            if (takeAudio && aex != null) {
                if (audioMaxUs > 0 && aTime > audioMaxUs) {
                    aTime = -1L
                    continue
                }
                aBuf.clear()
                val size = aex.readSampleData(aBuf, 0)
                if (size < 0) {
                    aTime = -1L
                    continue
                }
                info.set(0, size, aTime, aex.sampleFlags)
                muxer.writeSampleData(aTrack, aBuf, info)
                aex.advance()
                aTime = aex.sampleTime
            } else {
                vBuf.clear()
                val size = vex.readSampleData(vBuf, 0)
                if (size < 0) {
                    vTime = -1L
                    continue
                }
                info.set(0, size, vTime, vex.sampleFlags)
                muxer.writeSampleData(vTrack, vBuf, info)
                vex.advance()
                vTime = vex.sampleTime
                if (durationUs > 0 && vTime - lastReport > 250_000L) {
                    lastReport = vTime
                    onProgress((vTime.toFloat() / durationUs).coerceIn(0f, 1f))
                }
            }
        }
        onProgress(1f)
    }

    // ---------- audio extraction / transcoding ----------

    /**
     * Writes the video's audio to an .m4a file.
     * mono16k = small speech-friendly file for transcription (always re-encoded).
     * Otherwise AAC is stream-copied (lossless); other codecs are decoded and re-encoded to AAC.
     */
    fun extractAudioToFile(
        context: Context, source: Uri, out: File, mono16k: Boolean,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ): Int {
        if (!mono16k && audioMime(context, source) == AAC) {
            streamCopyAudio(context, source, out, onProgress, cancelled)
            return -1
        }
        return transcodeToAac(context, source, out, if (mono16k) 16000 else 0, if (mono16k) 32000 else 96000, onProgress, cancelled)
    }

    private fun streamCopyAudio(context: Context, source: Uri, out: File, onProgress: (Float) -> Unit, cancelled: () -> Boolean) {
        val ex = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            ex.setDataSource(context, source, null)
            val idx = findTrack(ex, "audio/")
            if (idx < 0) error("This file has no audio track.")
            val fmt = ex.getTrackFormat(idx)
            ex.selectTrack(idx)
            out.delete()
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val t = m.addTrack(fmt)
            m.start()
            started = true
            copySamples(ex, m, t, bufferFor(fmt), durationUs(fmt), 0L, onProgress, cancelled)
            m.stop()
            started = false
        } finally {
            val m2 = muxer
            if (m2 != null) {
                runCatching { if (started) m2.stop() }
                runCatching { m2.release() }
            }
            runCatching { ex.release() }
        }
    }

    /** Decode any Android-supported audio, mix to mono, optionally resample, encode as AAC (.m4a). targetRate 0 = keep. */
    fun transcodeToAac(
        context: Context, source: Uri, out: File, targetRate: Int, bitRate: Int,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ): Int {
        var peak = 0
        val ex = MediaExtractor()
        var decoder: MediaCodec? = null
        var writer: AacFileWriter? = null
        var resampler: LinearResampler? = null
        var finished = false
        try {
            ex.setDataSource(context, source, null)
            val idx = findTrack(ex, "audio/")
            if (idx < 0) error("This file has no audio track.")
            ex.selectTrack(idx)
            val fmt = ex.getTrackFormat(idx)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: error("Unknown audio format.")
            val totalUs = durationUs(fmt)
            val dec = MediaCodec.createDecoderByType(mime)
            decoder = dec
            dec.configure(fmt, null, null, 0)
            dec.start()
            var channels = runCatching { fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(2)
            var rate = runCatching { fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(44100)
            var pcmFloat = false
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            out.delete()
            while (!outputDone) {
                if (cancelled()) throw CancelledException()
                if (!inputDone) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val ib = dec.getInputBuffer(i) ?: error("Decoder input buffer unavailable.")
                        val size = ex.readSampleData(ib, 0)
                        if (size < 0) {
                            dec.queueInputBuffer(i, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = dec.outputFormat
                    channels = runCatching { f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(channels)
                    rate = runCatching { f.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(rate)
                    pcmFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    if (info.size > 0) {
                        val ob = dec.getOutputBuffer(o)
                        if (ob != null) {
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            ob.order(ByteOrder.LITTLE_ENDIAN)
                            val mono = toMono(ob, info.size, channels, pcmFloat)
                            peak = maxOf(peak, AudioStats.peak(mono))
                            val w = writer ?: run {
                                val outRate = if (targetRate > 0) targetRate else rate
                                val nw = AacFileWriter(out, outRate, bitRate)
                                writer = nw
                                if (outRate != rate) resampler = LinearResampler(rate, outRate)
                                nw
                            }
                            val rs = resampler
                            val chunk = if (rs != null) rs.process(mono, mono.size) else mono
                            w.write(chunk, chunk.size)
                        }
                        if (totalUs > 0) onProgress((info.presentationTimeUs.toFloat() / totalUs).coerceIn(0f, 1f))
                    }
                    dec.releaseOutputBuffer(o, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }
            val w = writer ?: error("No audio could be decoded from this file.")
            w.finish()
            finished = true
            onProgress(1f)
            return peak
        } finally {
            if (!finished) runCatching { writer?.abort() }
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { ex.release() }
        }
    }

    // ---------- MP3 extraction ----------

    private const val MPEG_AUDIO = "audio/mpeg"

    /**
     * Writes the video's audio to a standard .mp3 file (plays everywhere).
     * - MP3 tracks are copied frame-for-frame (lossless, instant).
     * - Everything else Android can decode (AAC, Opus, Vorbis, AC-3 …) is decoded and encoded with LAME.
     * Returns the peak sample level (0..32767) so the caller can warn about near-silent audio, or -1 if unknown.
     */
    fun extractAudioToMp3(
        context: Context, source: Uri, out: File, bitRateKbps: Int,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ): Int {
        if (audioMime(context, source) == MPEG_AUDIO) {
            streamCopyMp3(context, source, out, onProgress, cancelled)
            return -1
        }
        return transcodeToMp3(context, source, out, bitRateKbps, false, onProgress, cancelled)
    }

    /** MediaExtractor hands out raw MP3 frames, and concatenated MP3 frames are a valid .mp3 file. */
    private fun streamCopyMp3(context: Context, source: Uri, out: File, onProgress: (Float) -> Unit, cancelled: () -> Boolean) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, source, null)
            val idx = findTrack(ex, "audio/")
            if (idx < 0) error("This file has no audio track.")
            val fmt = ex.getTrackFormat(idx)
            ex.selectTrack(idx)
            out.parentFile?.mkdirs()
            out.delete()
            val totalUs = durationUs(fmt)
            val buffer = ByteBuffer.allocate(bufferFor(fmt))
            val bytes = ByteArray(buffer.capacity())
            var lastReport = -1_000_000L
            java.io.FileOutputStream(out).buffered(64 * 1024).use { os ->
                while (true) {
                    if (cancelled()) throw CancelledException()
                    buffer.clear()
                    val size = ex.readSampleData(buffer, 0)
                    if (size < 0) break
                    buffer.position(0)
                    buffer.get(bytes, 0, size)
                    os.write(bytes, 0, size)
                    val t = ex.sampleTime
                    if (totalUs > 0 && t - lastReport > 250_000L) {
                        lastReport = t
                        onProgress((t.toFloat() / totalUs).coerceIn(0f, 1f))
                    }
                    ex.advance()
                }
            }
            onProgress(1f)
        } catch (t: Throwable) {
            out.delete()
            throw t
        } finally {
            runCatching { ex.release() }
        }
    }

    /** Decode any Android-supported audio and encode it as MP3 (stereo is kept unless forceMono). */
    fun transcodeToMp3(
        context: Context, source: Uri, out: File, bitRateKbps: Int, forceMono: Boolean,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ): Int {
        var peak = 0
        val ex = MediaExtractor()
        var decoder: MediaCodec? = null
        var writer: Mp3FileWriter? = null
        var finished = false
        try {
            ex.setDataSource(context, source, null)
            val idx = findTrack(ex, "audio/")
            if (idx < 0) error("This file has no audio track.")
            ex.selectTrack(idx)
            val fmt = ex.getTrackFormat(idx)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: error("Unknown audio format.")
            val totalUs = durationUs(fmt)
            val dec = try {
                MediaCodec.createDecoderByType(mime)
            } catch (t: Throwable) {
                error("This phone cannot decode the video's audio format ($mime).")
            }
            decoder = dec
            dec.configure(fmt, null, null, 0)
            dec.start()
            var channels = runCatching { fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(2)
            var rate = runCatching { fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(44100)
            var pcmFloat = false
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            out.parentFile?.mkdirs()
            out.delete()
            while (!outputDone) {
                if (cancelled()) throw CancelledException()
                if (!inputDone) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val ib = dec.getInputBuffer(i) ?: error("Decoder input buffer unavailable.")
                        val size = ex.readSampleData(ib, 0)
                        if (size < 0) {
                            dec.queueInputBuffer(i, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = dec.outputFormat
                    channels = runCatching { f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(channels)
                    rate = runCatching { f.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(rate)
                    pcmFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    if (info.size > 0) {
                        val ob = dec.getOutputBuffer(o)
                        if (ob != null) {
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            ob.order(ByteOrder.LITTLE_ENDIAN)
                            val outCh = if (forceMono || channels < 2) 1 else 2
                            val w = writer ?: Mp3FileWriter(out, rate, outCh, bitRateKbps).also { writer = it }
                            val l = ShortArray(info.size / ((if (pcmFloat) 4 else 2) * channels.coerceAtLeast(1)))
                            val r = if (outCh == 2) ShortArray(l.size) else l
                            downmix(ob, channels, pcmFloat, l, r, outCh == 2)
                            peak = maxOf(peak, AudioStats.peak(l), if (r !== l) AudioStats.peak(r) else 0)
                            w.write(l, r, l.size)
                        }
                        if (totalUs > 0) onProgress((info.presentationTimeUs.toFloat() / totalUs).coerceIn(0f, 1f))
                    }
                    dec.releaseOutputBuffer(o, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }
            val w = writer ?: error("No audio could be decoded from this file.")
            w.finish()
            finished = true
            if (out.length() < 1000L) error("The MP3 file came out empty.")
            onProgress(1f)
            return peak
        } catch (t: Throwable) {
            if (!finished) out.delete()
            throw t
        } finally {
            if (!finished) runCatching { writer?.abort() }
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { ex.release() }
        }
    }

    /**
     * Splits interleaved PCM into left/right (stereo = true) or one mixed mono channel (written to [left]).
     * Surround (5.1 / 7.1, Android channel order FL FR FC LFE BL BR [SL SR]) is folded down to stereo.
     */
    private fun downmix(buf: ByteBuffer, channels: Int, isFloat: Boolean, left: ShortArray, right: ShortArray, stereo: Boolean) {
        val ch = channels.coerceAtLeast(1)
        val frames = left.size
        val sb = if (isFloat) null else buf.asShortBuffer()
        val fb = if (isFloat) buf.asFloatBuffer() else null
        val x = FloatArray(ch)
        val k = if (ch >= 8) 1f / (1f + 0.707f * 3f) else 1f / (1f + 0.707f * 2f)
        for (f in 0 until frames) {
            for (c in 0 until ch) x[c] = if (fb != null) fb.get() * 32767f else sb!!.get().toFloat()
            var l: Float
            var r: Float
            if (ch == 1) {
                l = x[0]; r = x[0]
            } else if (ch == 2) {
                l = x[0]; r = x[1]
            } else if (ch >= 6) {
                l = x[0] + 0.707f * x[2] + 0.707f * x[4]
                r = x[1] + 0.707f * x[2] + 0.707f * x[5]
                if (ch >= 8) { l += 0.707f * x[6]; r += 0.707f * x[7] }
                l *= k; r *= k
            } else {
                var sl = 0f; var sr = 0f; var nl = 0; var nr = 0
                for (c in 0 until ch) if (c % 2 == 0) { sl += x[c]; nl++ } else { sr += x[c]; nr++ }
                l = sl / nl; r = if (nr > 0) sr / nr else l
            }
            if (stereo) {
                left[f] = l.coerceIn(-32768f, 32767f).toInt().toShort()
                right[f] = r.coerceIn(-32768f, 32767f).toInt().toShort()
            } else {
                left[f] = ((l + r) / 2f).coerceIn(-32768f, 32767f).toInt().toShort()
            }
        }
    }

    private fun toMono(buf: ByteBuffer, size: Int, channels: Int, isFloat: Boolean): ShortArray {
        val ch = channels.coerceAtLeast(1)
        if (isFloat) {
            val fb = buf.asFloatBuffer()
            val frames = size / (4 * ch)
            val out = ShortArray(frames)
            for (f in 0 until frames) {
                var s = 0f
                for (c in 0 until ch) s += fb.get()
                out[f] = (s / ch * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
            }
            return out
        }
        val sb = buf.asShortBuffer()
        val frames = size / (2 * ch)
        val out = ShortArray(frames)
        for (f in 0 until frames) {
            var s = 0
            for (c in 0 until ch) s += sb.get().toInt()
            out[f] = (s / ch).toShort()
        }
        return out
    }

    // ---------- export ----------

    /**
     * Copies the video stream untouched and attaches the chosen audio (AAC; other formats are converted first).
     * audioUri != null -> replace. audioUri == null && keepOriginal -> keep original audio. Otherwise mute.
     */
    fun exportVideo(
        context: Context, video: VideoInfo, audioUri: Uri?, keepOriginal: Boolean, workDir: File, out: File,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ) {
        val videoUri = Uri.fromFile(video.file)
        var audioSrc: Uri? = null
        var base = 0f
        val candidate: Uri? = audioUri ?: (if (keepOriginal) videoUri else null)
        if (candidate != null) {
            val mime = audioMime(context, candidate)
            if (mime == null) {
                if (audioUri != null) error("The selected audio file has no audio track.")
            } else if (mime == AAC) {
                audioSrc = candidate
            } else {
                val t = File(workDir, "audio_aac.m4a")
                transcodeToAac(context, candidate, t, 0, 128_000, { onProgress(it * 0.3f) }, cancelled)
                audioSrc = Uri.fromFile(t)
                base = 0.3f
            }
        }
        val startBase = base

        val vex = MediaExtractor()
        var aex: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var started = false
        try {
            vex.setDataSource(context, videoUri, null)
            val vi = findTrack(vex, "video/")
            if (vi < 0) error("No video track was found.")
            val vf = vex.getTrackFormat(vi)
            vex.selectTrack(vi)
            out.delete()
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            if (video.rotation != 0) m.setOrientationHint(video.rotation)
            val vt = m.addTrack(vf)
            var at = -1
            var af: MediaFormat? = null
            val src = audioSrc
            if (src != null) {
                val ae = MediaExtractor()
                aex = ae
                ae.setDataSource(context, src, null)
                val ai = findTrack(ae, "audio/")
                if (ai < 0) error("The audio file has no audio track.")
                ae.selectTrack(ai)
                af = ae.getTrackFormat(ai)
                at = m.addTrack(af)
            }
            m.start()
            started = true
            val vdur = video.durationMs * 1000L
            val span = 1f - startBase
            // Video and audio are written in timestamp order (interleaved) so players find both tracks and RAM stays low.
            interleave(
                vex, vt, bufferFor(vf), aex, at, if (af != null) bufferFor(af) else 1,
                if (vdur > 0) vdur + 200_000L else 0L, m, vdur, { onProgress(startBase + span * it) }, cancelled
            )
            m.stop()
            started = false
        } catch (t: CancelledException) {
            throw t
        } catch (t: Throwable) {
            throw IllegalStateException(
                (t.message ?: "unsupported codec/container") +
                    ". The video stream is copied without re-encoding, so MP4-compatible video (H.264/H.265) is needed.", t
            )
        } finally {
            val m2 = muxer
            if (m2 != null) {
                runCatching { if (started) m2.stop() }
                runCatching { m2.release() }
            }
            runCatching { aex?.release() }
            runCatching { vex.release() }
        }
    }

    /** Copies a finished file into MediaStore (Movies/DubFlow or Music/DubFlow). */
    fun publish(
        context: Context, file: File, displayName: String, mime: String, isVideo: Boolean,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean
    ): Uri {
        val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (isVideo) "Movies/DubFlow" else "Music/DubFlow")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: error("Could not create the output file.")
        try {
            val total = file.length().coerceAtLeast(1L)
            val os = resolver.openOutputStream(uri) ?: error("Could not open the output file.")
            os.use { o ->
                FileInputStream(file).use { ins ->
                    val buf = ByteArray(256 * 1024)
                    var copied = 0L
                    while (true) {
                        if (cancelled()) throw CancelledException()
                        val n = ins.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        copied += n
                        onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return uri
    }
}
