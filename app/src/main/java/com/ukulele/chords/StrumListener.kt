package com.ukulele.chords

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper

/** Records from the microphone on a background thread and reports levels and verdicts on the UI thread. */
class StrumListener(private val tuning: IntArray, private val cb: Callback) {

    interface Callback {
        fun onLevel(level: Float)
        fun onVerdict(v: Verdict)
        fun onListenError(message: String)
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    @Volatile private var cancelled = false
    @Volatile private var tracker: StrumTracker? = null
    @Volatile private var currentFrets = IntArray(4)
    private var thread: Thread? = null

    fun setChord(frets: IntArray) {
        currentFrets = frets.clone()
        tracker?.setChord(frets)
    }

    fun start() {
        if (running) return
        running = true
        cancelled = false
        val t = Thread { record() }
        thread = t
        t.start()
    }

    fun stop() {
        cancelled = true
        running = false
        try {
            thread?.join(400)
        } catch (e: InterruptedException) {
            // ignore
        }
        thread = null
    }

    private fun post(block: () -> Unit) {
        main.post { if (!cancelled) block() }
    }

    private fun record() {
        var rec: AudioRecord? = null
        var error: String? = null
        try {
            var sr = 0
            for (r in intArrayOf(44100, 48000)) {
                val min = AudioRecord.getMinBufferSize(r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (min <= 0) continue
                val candidate = AudioRecord(
                    MediaRecorder.AudioSource.MIC, r, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 16384 * 2)
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    rec = candidate
                    sr = r
                    break
                }
                candidate.release()
            }
            val r0 = rec
            if (r0 == null) {
                error = "Could not open the microphone."
            } else {
                val analyzer = ChordAnalyzer(tuning, sr)
                val t = StrumTracker(analyzer, sr)
                t.setChord(currentFrets)
                tracker = t
                t.setChord(currentFrets)
                r0.startRecording()
                val buf = ShortArray(1024)
                while (running) {
                    val n = r0.read(buf, 0, buf.size)
                    if (n < 0) {
                        error = "Microphone error ($n)."
                        break
                    }
                    if (n == 0) continue
                    val v = t.feed(buf, n)
                    val lvl = t.level
                    post { cb.onLevel(lvl) }
                    if (v != null) post { cb.onVerdict(v) }
                }
            }
        } catch (e: SecurityException) {
            error = "Microphone permission is missing."
        } catch (e: Exception) {
            error = "Audio error: " + e.message
        } finally {
            try {
                rec?.stop()
            } catch (e: Exception) {
                // ignore
            }
            try {
                rec?.release()
            } catch (e: Exception) {
                // ignore
            }
            running = false
        }
        val msg = error
        if (msg != null) post { cb.onListenError(msg) }
    }
}
