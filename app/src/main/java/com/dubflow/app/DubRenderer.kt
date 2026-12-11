package com.dubflow.app

import java.io.File

/** Speaks every line with a voice that matches the speaker's gender, places it on the timeline and encodes one AAC track. */
object DubRenderer {
    const val RATE = 24000

    private class Placed(val start: Long, val samples: ShortArray)

    class Report(
        val lines: Int, val failed: Int, val spedUp: Int, val overlaps: Int,
        val providers: Set<String>, val firstError: String?
    ) {
        fun summary(): String {
            val sb = StringBuilder("$lines lines voiced")
            if (providers.isNotEmpty()) sb.append(" with ").append(providers.joinToString(" + "))
            if (spedUp > 0) sb.append(" · $spedUp sped up to fit")
            if (overlaps > 0) sb.append(" · $overlaps still overlap the next line")
            if (failed > 0) sb.append(" · $failed failed (${firstError ?: "unknown error"})")
            return sb.toString()
        }
    }

    fun render(
        synth: (String, Gender) -> SpeechResult, segments: List<Segment>,
        genderOf: (String) -> Gender, totalMs: Long, maxSpeed: Float, out: File,
        onProgress: (Float, String) -> Unit, cancelled: () -> Boolean, asMp3: Boolean = false
    ): Report {
        val n = segments.size
        if (n == 0) error("There are no lines to speak.")
        val placed = ArrayList<Placed>()
        var failed = 0
        var consecutive = 0
        var spedUp = 0
        var overlaps = 0
        var firstError: String? = null
        val providers = LinkedHashSet<String>()

        for (i in 0 until n) {
            if (cancelled()) throw CancelledException()
            val seg = segments[i]
            onProgress(0.8f * i / n, "Speaking line ${i + 1} of $n")
            val res = synth(seg.text, genderOf(seg.speaker))
            val pcm = res.pcm
            if (pcm == null) {
                failed++
                consecutive++
                if (firstError == null) firstError = res.error
                if (consecutive >= 3) error("Voice generation keeps failing: ${res.error}")
                continue
            }
            consecutive = 0
            providers.add(res.provider)
            var samples = pcm.samples
            if (pcm.rate != RATE) samples = LinearResampler(pcm.rate, RATE).process(samples, samples.size)

            val nextStartMs = if (i + 1 < n) segments[i + 1].startMs
            else if (totalMs > seg.startMs) totalMs else seg.startMs + samples.size * 1000L / RATE
            val avail = ((nextStartMs - seg.startMs) * RATE / 1000).coerceAtLeast(1L)
            if (samples.size > avail) {
                val factor = (samples.size.toDouble() / avail).coerceAtMost(maxSpeed.toDouble())
                if (factor > 1.02) {
                    samples = LinearResampler((RATE * factor).toInt(), RATE).process(samples, samples.size)
                    spedUp++
                }
                if (samples.size > avail + RATE / 10) overlaps++
            }
            placed.add(Placed(seg.startMs * RATE / 1000, samples))
        }
        if (placed.isEmpty()) error("No voice could be generated: ${firstError ?: "unknown error"}")

        // Silence guard + auto gain: a quiet or empty voice track is the classic "no sound" export.
        var peak = 0
        for (p in placed) peak = maxOf(peak, AudioStats.peak(p.samples))
        if (peak < 150) error("The generated voice is silent. Check the voice provider or the phone's voice data, then try again.")
        val gain = if (peak < 20000) minOf(4f, 26000f / peak) else 1f

        val sorted = placed.sortedBy { it.start }
        var total = totalMs * RATE / 1000
        for (p in sorted) total = maxOf(total, p.start + p.samples.size)

        // Audio projects get a plain MP3; video projects keep AAC (needed inside an MP4).
        val aac = if (asMp3) null else AacFileWriter(out, RATE, 48_000)
        val mp3 = if (asMp3) Mp3FileWriter(out, RATE, 1, 128) else null
        try {
            val block = 4096
            val acc = IntArray(block)
            val chunk = ShortArray(block)
            var pos = 0L
            var first = 0
            var lastReport = 0L
            while (pos < total) {
                if (cancelled()) throw CancelledException()
                val len = minOf(block.toLong(), total - pos).toInt()
                java.util.Arrays.fill(acc, 0, len, 0)
                while (first < sorted.size && sorted[first].start + sorted[first].samples.size <= pos) first++
                var k = first
                while (k < sorted.size && sorted[k].start < pos + len) {
                    val p = sorted[k]
                    val from = maxOf(pos, p.start)
                    val to = minOf(pos + len, p.start + p.samples.size)
                    var s = from
                    while (s < to) {
                        acc[(s - pos).toInt()] += p.samples[(s - p.start).toInt()].toInt()
                        s++
                    }
                    k++
                }
                for (j in 0 until len) chunk[j] = (acc[j] * gain).toInt().coerceIn(-32768, 32767).toShort()
                if (mp3 != null) mp3.write(chunk, chunk, len) else aac?.write(chunk, len)
                pos += len
                if (pos - lastReport > RATE * 2L) {
                    lastReport = pos
                    onProgress(0.8f + 0.2f * (pos.toFloat() / total), "Encoding audio")
                }
            }
            if (mp3 != null) mp3.finish() else aac?.finish()
        } catch (t: Throwable) {
            aac?.abort()
            mp3?.abort()
            throw t
        }
        return Report(n - failed, failed, spedUp, overlaps, providers, firstError)
    }
}
