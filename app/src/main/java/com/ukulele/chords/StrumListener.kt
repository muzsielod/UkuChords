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
        fun onPatternFeedback(feedback: PatternFeedback) {}
        fun onPitchUpdate(frame: PitchFrame) {}
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    @Volatile private var cancelled = false
    @Volatile private var tracker: StrumTracker? = null
    @Volatile private var patternTracker: PatternAudioTracker? = null
    @Volatile private var currentFrets = IntArray(4)
    @Volatile private var currentPattern: PracticePattern? = null
    @Volatile private var pitchMode = false
    @Volatile private var tunerMode = false
    private var thread: Thread? = null

    fun setChord(frets: IntArray) {
        currentFrets = frets.clone()
        tracker?.setChord(frets)
    }

    /** Enable or change the pattern recognizer while the microphone is running. */
    fun setPattern(pattern: PracticePattern?) {
        currentPattern = pattern
        patternTracker?.setPattern(pattern)
    }

    fun setPitchMode(enabled: Boolean) { pitchMode = enabled }
    fun setTunerMode(enabled: Boolean) { tunerMode = enabled }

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
                val patternAudio = PatternAudioTracker(tuning, sr)
                patternAudio.setPattern(currentPattern)
                patternTracker = patternAudio
                val pitchSamples = FloatArray(8192)
                val pitchWindow = FloatArray(8192)
                var pitchWrite = 0
                var pitchCount = 0
                var pitchSinceFrame = 0
                val pitchAnalyzer = LivePitchAnalyzer(sr, tuning)
                r0.startRecording()
                val buf = ShortArray(1024)
                while (running) {
                    val n = r0.read(buf, 0, buf.size)
                    if (n < 0) {
                        error = "Microphone error ($n)."
                        break
                    }
                    if (n == 0) continue
                    if (pitchMode) {
                        for (i in 0 until n) {
                            pitchSamples[pitchWrite] = buf[i] / 32768f
                            pitchWrite = (pitchWrite + 1) % pitchSamples.size
                            if (pitchCount < pitchSamples.size) pitchCount++
                            pitchSinceFrame++
                        }
                        if (pitchCount == pitchSamples.size && pitchSinceFrame >= 4096) {
                            pitchSinceFrame = 0
                            for (i in pitchWindow.indices) pitchWindow[i] = pitchSamples[(pitchWrite + i) % pitchSamples.size]
                            val frame = pitchAnalyzer.analyze(pitchWindow, tunerMode)
                            post { cb.onPitchUpdate(frame) }
                        }
                    }
                    val selectedPattern = currentPattern
                    var v: Verdict? = null
                    val lvl: Float
                    if (selectedPattern != null) {
                        val feedback = patternAudio.feed(buf, n)
                        for (item in feedback) post { cb.onPatternFeedback(item) }
                        lvl = patternAudio.level
                    } else if (pitchMode) {
                        lvl = 0f
                    } else {
                        v = t.feed(buf, n)
                        lvl = t.level
                    }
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
            tracker = null
            patternTracker = null
        }
        val msg = error
        if (msg != null) post { cb.onListenError(msg) }
    }
}
