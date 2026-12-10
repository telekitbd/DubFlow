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

/** Android-native stream-copy remuxing. Source codecs must be supported by the MP4 muxer. */
object MediaPipeline {
    data class Result(val uri: Uri?, val message: String, val mimeType: String? = null)

    fun extractAudio(context: Context, video: Uri): Result {
        var extractorForCleanup: MediaExtractor? = null
        var muxerForCleanup: MediaMuxer? = null
        var output: Uri? = null
        return try {
            val source = MediaExtractor().apply { setDataSource(context, video, null) }
            extractorForCleanup = source
            val audioIndex = (0 until source.trackCount).firstOrNull { index ->
                source.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return Result(null, "This video does not contain an audio track.")

            val format = source.getTrackFormat(audioIndex)
            val name = "DubFlow_Audio_${stamp()}.m4a"
            val outputUri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/DubFlow")
            }) ?: return Result(null, "Could not create the output audio file.")
            output = outputUri

            val descriptor = context.contentResolver.openFileDescriptor(outputUri, "rw")
                ?: return Result(null, "Could not open the output file.")
            descriptor.use { pfd ->
                val outputMuxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                muxerForCleanup = outputMuxer
                source.selectTrack(audioIndex)
                val outputTrack = outputMuxer.addTrack(format)
                outputMuxer.start()
                copySamples(source, outputMuxer, outputTrack)
                outputMuxer.stop()
            }
            Result(output, "Audio extracted to Music/DubFlow/$name", "audio/mp4")
        } catch (t: Throwable) {
            output?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            Result(null, "Audio extraction failed: ${t.message ?: "unsupported container or codec"}")
        } finally {
            runCatching { muxerForCleanup?.release() }
            runCatching { extractorForCleanup?.release() }
        }
    }

    /** Replaces or removes the video's audio while copying the video stream into an MP4 container. */
    fun replaceAudio(context: Context, video: Uri, replacementAudio: Uri?, muteOriginal: Boolean): Result {
        var videoExtractorForCleanup: MediaExtractor? = null
        var audioExtractorForCleanup: MediaExtractor? = null
        var muxerForCleanup: MediaMuxer? = null
        var output: Uri? = null
        return try {
            val sourceVideo = MediaExtractor().apply { setDataSource(context, video, null) }
            videoExtractorForCleanup = sourceVideo
            val videoIndex = (0 until sourceVideo.trackCount).firstOrNull { index ->
                sourceVideo.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return Result(null, "No video track was found.")
            val videoFormat = sourceVideo.getTrackFormat(videoIndex)

            val name = "DubFlow_Dubbed_${stamp()}.mp4"
            val outputUri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/DubFlow")
            }) ?: return Result(null, "Could not create the output video file.")
            output = outputUri

            val descriptor = context.contentResolver.openFileDescriptor(outputUri, "rw")
                ?: return Result(null, "Could not open the output video file.")
            descriptor.use { pfd ->
                val outputMuxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                muxerForCleanup = outputMuxer
                sourceVideo.selectTrack(videoIndex)
                val outputVideoTrack = outputMuxer.addTrack(videoFormat)
                var outputAudioTrack = -1
                var sourceAudio: MediaExtractor? = null

                if (replacementAudio != null) {
                    val replacement = MediaExtractor().apply { setDataSource(context, replacementAudio, null) }
                    audioExtractorForCleanup = replacement
                    val audioIndex = (0 until replacement.trackCount).firstOrNull { index ->
                        replacement.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                    } ?: error("The selected file contains no audio track.")
                    replacement.selectTrack(audioIndex)
                    outputAudioTrack = outputMuxer.addTrack(replacement.getTrackFormat(audioIndex))
                    sourceAudio = replacement
                } else if (!muteOriginal) {
                    val originalAudioIndex = (0 until sourceVideo.trackCount).firstOrNull { index ->
                        sourceVideo.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                    }
                    if (originalAudioIndex != null) {
                        val originalAudio = MediaExtractor().apply { setDataSource(context, video, null) }
                        audioExtractorForCleanup = originalAudio
                        originalAudio.selectTrack(originalAudioIndex)
                        outputAudioTrack = outputMuxer.addTrack(originalAudio.getTrackFormat(originalAudioIndex))
                        sourceAudio = originalAudio
                    }
                }

                val rotation = readRotation(context, video)
                if (rotation != 0) outputMuxer.setOrientationHint(rotation)
                outputMuxer.start()
                copySamples(sourceVideo, outputMuxer, outputVideoTrack)
                val audioToCopy = sourceAudio
                if (outputAudioTrack >= 0 && audioToCopy != null) {
                    copySamples(audioToCopy, outputMuxer, outputAudioTrack)
                }
                outputMuxer.stop()
            }
            Result(output, "Dubbed video saved to Movies/DubFlow/$name", "video/mp4")
        } catch (t: Throwable) {
            output?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            Result(null, "Export failed: ${t.message ?: "codec/container not supported for MP4 stream copy"}. Try an MP4/H.264 video with AAC audio.")
        } finally {
            runCatching { muxerForCleanup?.release() }
            runCatching { videoExtractorForCleanup?.release() }
            runCatching { audioExtractorForCleanup?.release() }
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

    private fun readRotation(context: Context, uri: Uri): Int {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            val videoIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return 0
            runCatching { extractor.getTrackFormat(videoIndex).getInteger("rotation-degrees") }.getOrDefault(0)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
}
