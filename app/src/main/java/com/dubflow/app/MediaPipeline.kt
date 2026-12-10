package com.dubflow.app

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Android-native remuxing. It does not re-encode; source codecs must be supported by the MP4 muxer. */
object MediaPipeline {
    data class Result(val uri: Uri?, val message: String, val mimeType: String? = null)

    fun extractAudio(context: Context, video: Uri): Result {
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var output: Uri? = null
        return try {
            extractor = MediaExtractor().apply { setDataSource(context, video, null) }
            val audioIndex = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return Result(null, "This video does not contain an audio track.")
            val format = extractor.getTrackFormat(audioIndex)
            val name = "DubFlow_Audio_${stamp()}.m4a"
            output = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/DubFlow")
            }) ?: return Result(null, "Could not create the output audio file.")
            val pfd = context.contentResolver.openFileDescriptor(output, "rw") ?: return Result(null, "Could not open the output file.")
            pfd.use {
                muxer = MediaMuxer(it.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                extractor.selectTrack(audioIndex)
                val outTrack = muxer.addTrack(format)
                muxer.start()
                copySamples(extractor, muxer, outTrack)
                muxer.stop()
            }
            Result(output, "Audio extracted to Music/DubFlow/$name", "audio/mp4")
        } catch (t: Throwable) {
            output?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            Result(null, "Audio extraction failed: ${t.message ?: "unsupported container or codec"}")
        } finally {
            runCatching { muxer?.release() }; runCatching { extractor?.release() }
        }
    }

    /** Replaces the video's audio by stream-copying video and the selected audio into an MP4 container. */
    fun replaceAudio(context: Context, video: Uri, replacementAudio: Uri?, muteOriginal: Boolean): Result {
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var output: Uri? = null
        return try {
            videoExtractor = MediaExtractor().apply { setDataSource(context, video, null) }
            val videoIndex = (0 until videoExtractor.trackCount).firstOrNull {
                videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return Result(null, "No video track was found.")
            val videoFormat = videoExtractor.getTrackFormat(videoIndex)
            val name = "DubFlow_Dubbed_${stamp()}.mp4"
            output = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/DubFlow")
            }) ?: return Result(null, "Could not create the output video file.")
            val pfd = context.contentResolver.openFileDescriptor(output, "rw") ?: return Result(null, "Could not open the output video file.")
            pfd.use {
                muxer = MediaMuxer(it.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                videoExtractor.selectTrack(videoIndex)
                val outVideoTrack = muxer.addTrack(videoFormat)
                var outAudioTrack = -1
                if (replacementAudio != null) {
                    audioExtractor = MediaExtractor().apply { setDataSource(context, replacementAudio, null) }
                    val audioIndex = (0 until audioExtractor.trackCount).firstOrNull {
                        audioExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                    } ?: return Result(null, "The selected file contains no audio track.")
                    audioExtractor.selectTrack(audioIndex)
                    outAudioTrack = muxer.addTrack(audioExtractor.getTrackFormat(audioIndex))
                } else if (!muteOriginal) {
                    val originalAudioIndex = (0 until videoExtractor.trackCount).firstOrNull {
                        videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                    }
                    if (originalAudioIndex != null) {
                        // Re-open source because the video extractor has already selected its video track.
                        val originalAudio = MediaExtractor().apply { setDataSource(context, video, null) }
                        originalAudio.selectTrack(originalAudioIndex)
                        audioExtractor = originalAudio
                        outAudioTrack = muxer.addTrack(originalAudio.getTrackFormat(originalAudioIndex))
                    }
                }
                muxer.setOrientationHint(readRotation(context, video))
                muxer.start()
                copySamples(videoExtractor, muxer, outVideoTrack)
                if (outAudioTrack >= 0 && audioExtractor != null) copySamples(audioExtractor, muxer, outAudioTrack)
                muxer.stop()
            }
            Result(output, "Dubbed video saved to Movies/DubFlow/$name", "video/mp4")
        } catch (t: Throwable) {
            output?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            Result(null, "Export failed: ${t.message ?: "codec/container not supported for MP4 stream copy"}. Try an MP4/H.264 video with AAC audio.")
        } finally {
            runCatching { muxer?.release() }; runCatching { videoExtractor?.release() }; runCatching { audioExtractor?.release() }
        }
    }

    private fun copySamples(extractor: MediaExtractor, muxer: MediaMuxer, outputTrack: Int) {
        val buffer = ByteBuffer.allocate(2 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.offset = 0
            info.size = size
            info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
            info.flags = extractor.sampleFlags
            muxer.writeSampleData(outputTrack, buffer, info)
            extractor.advance()
        }
    }

    private fun readRotation(context: Context, uri: Uri): Int = runCatching {
        val ex = MediaExtractor().apply { setDataSource(context, uri, null) }
        val rotation = ex.getTrackFormat((0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true })
            .getIntegerOrNull("rotation-degrees") ?: 0
        ex.release(); rotation
    }.getOrDefault(0)

    private fun MediaFormat.getIntegerOrNull(key: String): Int? = runCatching { getInteger(key) }.getOrNull()
    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
}
