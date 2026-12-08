package com.ukulele.chords

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Random

class MainActivity : Activity(), StrumListener.Callback {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val REQ_MIC = 17

    private lateinit var prefs: SharedPreferences
    private var tuning: IntArray = Tunings.PRESETS[0].midi.clone()
    private var cards: List<Chord> = emptyList()
    private var order = IntArray(0)
    private var pos = 0
    private val learned = HashSet<String>()
    private var listener: StrumListener? = null
    private var ready = false
    private var micAsked = false
    private val rnd = Random()

    private lateinit var root: LinearLayout
    private lateinit var board: FretboardView
    private lateinit var boardCard: FrameLayout
    private lateinit var topBar: LinearLayout
    private lateinit var progressView: TextView
    private lateinit var chordsBtn: Button
    private lateinit var menuBtn: Button
    private lateinit var header: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var subView: TextView
    private lateinit var levelView: TextView
    private lateinit var hintView: TextView
    private lateinit var meter: MeterView
    private lateinit var buttons: LinearLayout
    private lateinit var learnedBtn: Button
    private lateinit var nextBtn: Button

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The player has both hands on the ukulele: never let the screen dim or lock while the app is open.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("ukulele", MODE_PRIVATE)
        buildViews()
        applyLayout()
        setContentView(root)

        val saved = Tunings.parse(prefs.getString("tuning", null))
        if (saved != null) {
            tuning = saved
            loadLearned()
            rebuild()
            ready = true
        } else {
            // First start: pick the tuning (standard is preselected). Listening starts after that.
            rebuild()
            showTuningDialog(true)
        }
    }

    override fun onResume() {
        super.onResume()
        if (ready) ensureListening()
    }

    override fun onPause() {
        stopListening()
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyLayout()
        board.invalidate()
    }

    // ------------------------------------------------------------------ views

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = dp(radiusDp).toFloat()
        return d
    }

    private fun styleButton(b: Button, bg: Int, sizeSp: Float, minHeightDp: Int) {
        b.isAllCaps = false
        b.setTextColor(Pal.WHITE)
        b.textSize = sizeSp
        b.typeface = Typeface.DEFAULT_BOLD
        b.background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(bg, 14), null)
        b.stateListAnimator = null
        b.minHeight = dp(minHeightDp)
        b.minimumHeight = dp(minHeightDp)
        b.setPadding(dp(14), 0, dp(14), 0)
    }

    private fun buildViews() {
        root = LinearLayout(this)
        root.setBackgroundColor(Pal.BG)
        root.setPadding(dp(14), dp(10), dp(14), dp(12))

        board = FretboardView(this)
        boardCard = FrameLayout(this)
        boardCard.background = rounded(Pal.PANEL, 22)
        boardCard.setPadding(dp(8), dp(8), dp(8), dp(8))
        boardCard.addView(board, FrameLayout.LayoutParams(MATCH, MATCH))

        progressView = TextView(this)
        progressView.setTextColor(Pal.MUTED)
        progressView.textSize = 14f
        progressView.gravity = Gravity.CENTER_VERTICAL
        chordsBtn = Button(this)
        chordsBtn.text = "Chords"
        styleButton(chordsBtn, Pal.PANEL2, 14f, 38)
        chordsBtn.setOnClickListener { showChordList() }
        menuBtn = Button(this)
        menuBtn.text = "Settings"
        styleButton(menuBtn, Pal.PANEL2, 14f, 38)
        menuBtn.setOnClickListener { showMenu() }
        topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBar.addView(progressView, LinearLayout.LayoutParams(0, WRAP, 1f))
        topBar.addView(chordsBtn, LinearLayout.LayoutParams(WRAP, WRAP))
        val gap = LinearLayout.LayoutParams(WRAP, WRAP)
        gap.leftMargin = dp(8)
        topBar.addView(menuBtn, gap)

        titleView = TextView(this)
        titleView.setTextColor(Pal.TEXT)
        titleView.typeface = Typeface.DEFAULT_BOLD
        titleView.gravity = Gravity.CENTER
        titleView.includeFontPadding = false
        subView = TextView(this)
        subView.setTextColor(Pal.MUTED)
        subView.textSize = 14f
        subView.gravity = Gravity.CENTER
        levelView = TextView(this)
        levelView.setTextColor(Pal.ACCENT)
        levelView.textSize = 13f
        levelView.typeface = Typeface.DEFAULT_BOLD
        levelView.gravity = Gravity.CENTER
        header = LinearLayout(this)
        header.orientation = LinearLayout.VERTICAL
        header.gravity = Gravity.CENTER_HORIZONTAL
        header.addView(levelView, LinearLayout.LayoutParams(MATCH, WRAP))
        header.addView(titleView, LinearLayout.LayoutParams(MATCH, WRAP))
        header.addView(subView, LinearLayout.LayoutParams(MATCH, WRAP))

        hintView = TextView(this)
        hintView.setTextColor(Pal.TEXT)
        hintView.textSize = 16f
        hintView.gravity = Gravity.CENTER
        hintView.minLines = 3
        hintView.setOnClickListener { onHintTapped() }

        meter = MeterView(this)

        learnedBtn = Button(this)
        learnedBtn.setOnClickListener { toggleLearned() }
        nextBtn = Button(this)
        nextBtn.text = "Next  \u2192"
        styleButton(nextBtn, Pal.ACCENT, 18f, 56)
        nextBtn.setOnClickListener { goNext() }
        buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val lp1 = LinearLayout.LayoutParams(0, WRAP, 1f)
        lp1.rightMargin = dp(6)
        val lp2 = LinearLayout.LayoutParams(0, WRAP, 1f)
        lp2.leftMargin = dp(6)
        buttons.addView(learnedBtn, lp1)
        buttons.addView(nextBtn, lp2)
    }

    private fun detach(v: View) {
        (v.parent as? ViewGroup)?.removeView(v)
    }

    /** Portrait: chord name on top, big diagram, feedback and buttons at the bottom. Landscape: diagram left, controls right. */
    private fun applyLayout() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        detach(topBar); detach(header); detach(boardCard); detach(hintView); detach(meter); detach(buttons)
        root.removeAllViews()
        if (!land) {
            root.orientation = LinearLayout.VERTICAL
            titleView.textSize = 44f
            root.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))
            root.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))
            val bp = LinearLayout.LayoutParams(MATCH, 0, 1f)
            bp.topMargin = dp(8); bp.bottomMargin = dp(8)
            root.addView(boardCard, bp)
            root.addView(hintView, LinearLayout.LayoutParams(MATCH, WRAP))
            val mp = LinearLayout.LayoutParams(MATCH, dp(8))
            mp.topMargin = dp(8); mp.bottomMargin = dp(12)
            root.addView(meter, mp)
            root.addView(buttons, LinearLayout.LayoutParams(MATCH, WRAP))
        } else {
            root.orientation = LinearLayout.HORIZONTAL
            titleView.textSize = 38f
            val bp = LinearLayout.LayoutParams(0, MATCH, 1.25f)
            bp.rightMargin = dp(12)
            root.addView(boardCard, bp)
            val side = LinearLayout(this)
            side.orientation = LinearLayout.VERTICAL
            side.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))
            val hp = LinearLayout.LayoutParams(MATCH, WRAP)
            hp.topMargin = dp(6)
            side.addView(header, hp)
            side.addView(hintView, LinearLayout.LayoutParams(MATCH, 0, 1f))
            val mp = LinearLayout.LayoutParams(MATCH, dp(8))
            mp.topMargin = dp(6); mp.bottomMargin = dp(10)
            side.addView(meter, mp)
            side.addView(buttons, LinearLayout.LayoutParams(MATCH, WRAP))
            val scroll = ScrollView(this)
            scroll.isFillViewport = true
            scroll.isVerticalScrollBarEnabled = false
            scroll.addView(side, FrameLayout.LayoutParams(MATCH, MATCH))
            root.addView(scroll, LinearLayout.LayoutParams(0, MATCH, 1f))
        }
        styleLearnedButton()
    }

    private fun styleLearnedButton() {
        val l = cards.isNotEmpty() && isLearned(current())
        learnedBtn.text = if (l) "\u2713  Learned" else "Mark as learned"
        styleButton(learnedBtn, if (l) 0xFF1E9E57.toInt() else Pal.PANEL2, 17f, 56)
    }

    // ------------------------------------------------------------------ chord state

    private fun current(): Chord = cards[order[pos]]
    private fun learnedKey(c: Chord): String = Tunings.key(tuning) + "/" + c.key
    private fun isLearned(c: Chord): Boolean = learned.contains(learnedKey(c))

    private fun loadLearned() {
        learned.clear()
        val s = prefs.getStringSet("learned", null)
        if (s != null) learned.addAll(s)
    }

    private fun saveLearned() {
        prefs.edit().putStringSet("learned", HashSet(learned)).apply()
    }

    private fun firstUnlearned(): Int {
        for (p in order.indices) if (!isLearned(cards[order[p]])) return p
        return 0
    }

    /** (Re)creates the chord list and a fresh random order for the current tuning. */
    private fun rebuild() {
        cards = Chords.build(tuning)
        order = Chords.buildOrder(cards, rnd)
        pos = firstUnlearned()
        showCurrent()
    }

    private fun stringNames(): Array<String> = Array(4) { Notes.name(tuning[it]) }

    private fun showCurrent() {
        val c = current()
        board.setChord(c.frets, c.fingers, c.baseFret, c.fretCount, stringNames())
        titleView.text = c.title
        var sub = c.longName
        if (c.aliases.isNotEmpty()) sub += "\nalso: " + c.aliases.joinToString(", ")
        subView.text = sub
        levelView.text = "LEVEL " + c.level + "  \u00B7  " + Chords.levelName(c.level).uppercase()
        refreshProgress()
        styleLearnedButton()
        meter.clear()
        listener?.setChord(c.frets)
        setHintIdle()
    }

    private fun refreshProgress() {
        var n = 0
        for (c in cards) if (isLearned(c)) n++
        progressView.text = "Learned $n / ${cards.size}"
    }

    private fun toggleLearned() {
        val k = learnedKey(current())
        if (!learned.remove(k)) learned.add(k)
        saveLearned()
        refreshProgress()
        styleLearnedButton()
    }

    private fun goNext() {
        val n = order.size
        var p = pos
        for (step in 1..n) {
            p = (p + 1) % n
            if (!isLearned(cards[order[p]])) {
                pos = p
                showCurrent()
                return
            }
        }
        Toast.makeText(this, "You have learned every chord! Reset progress in Settings to practise again.", Toast.LENGTH_LONG).show()
    }

    // ------------------------------------------------------------------ feedback

    private fun setHint(text: String, color: Int) {
        hintView.text = text
        hintView.setTextColor(color)
    }

    private fun setHintIdle() {
        board.setStatus(IntArray(4))
        if (ready && !hasMic()) {
            setHint("Microphone is off \u2014 tap here to allow it, so I can hear your ukulele.", Pal.MUTED)
        } else {
            setHint("Press the chord and strum all four strings.\nI'm listening\u2026", Pal.MUTED)
        }
    }

    override fun onLevel(level: Float) {
        meter.setLevel(level)
    }

    override fun onVerdict(v: Verdict) {
        if (v.unclear()) {
            board.setStatus(IntArray(4))
            setHint("I can't hear a clear chord \u2014 strum all four strings together.", Pal.MUTED)
            return
        }
        board.setStatus(v.status)
        if (v.allOk()) {
            setHint("\u2713  Perfect! All four strings are right.", Pal.GREEN)
            return
        }
        val c = current()
        var bad = 0
        for (s in v.status) if (s != ST_OK) bad++
        val sb = StringBuilder("Not quite yet:")
        var listed = 0
        for (i in 0 until 4) {
            if (v.status[i] == ST_OK) continue
            if (listed >= 2) break
            val name = Notes.name(tuning[i]) + " string"
            sb.append('\n')
            if (v.status[i] == ST_WRONG) {
                val f = v.foundFret[i]
                val want = c.frets[i]
                sb.append(name)
                sb.append(if (f == 0) " sounds open" else " sounds like fret $f")
                sb.append(" \u2014 it should be ")
                sb.append(if (want == 0) "open" else "fret $want")
            } else {
                sb.append(name).append(" isn't ringing \u2014 press it firmly")
            }
            listed++
        }
        if (bad > 2) sb.append("\n\u2026and ").append(bad - 2).append(" more")
        setHint(sb.toString(), Pal.TEXT)
    }

    override fun onListenError(message: String) {
        listener = null
        setHint(message, Pal.RED)
    }

    // ------------------------------------------------------------------ microphone

    private fun hasMic(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun askMic() {
        micAsked = true
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
    }

    private fun ensureListening() {
        if (hasMic()) {
            startListening()
        } else {
            setHintIdle()
            if (!micAsked) askMic()
        }
    }

    private fun startListening() {
        if (listener != null) return
        val l = StrumListener(tuning, this)
        l.setChord(current().frets)
        listener = l
        l.start()
        setHintIdle()
    }

    private fun stopListening() {
        listener?.stop()
        listener = null
        meter.clear()
    }

    private fun onHintTapped() {
        if (!ready || hasMic()) return
        if (micAsked && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            startActivity(i)
        } else {
            askMic()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (ready) startListening()
            } else {
                setHint("Microphone permission was denied \u2014 tap here to allow it.", Pal.RED)
            }
        }
    }

    // ------------------------------------------------------------------ dialogs

    private fun showMenu() {
        val items = arrayOf("Change tuning\u2026", "Reshuffle order", "Reset learned chords", "Tips for best listening")
        AlertDialog.Builder(this)
            .setTitle("Tuning: " + Tunings.label(tuning))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showTuningDialog(false)
                    1 -> {
                        order = Chords.buildOrder(cards, rnd)
                        pos = firstUnlearned()
                        showCurrent()
                    }
                    2 -> confirmReset()
                    3 -> showTips()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle("Reset learned chords?")
            .setMessage("All chords will be marked as not learned (for the current tuning).")
            .setPositiveButton("Reset") { _, _ ->
                val prefix = Tunings.key(tuning) + "/"
                learned.removeAll { it.startsWith(prefix) }
                saveLearned()
                pos = firstUnlearned()
                showCurrent()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showTips() {
        AlertDialog.Builder(this)
            .setTitle("Tips for best listening")
            .setMessage(
                "\u2022 Tune your ukulele first.\n" +
                    "\u2022 Use a quiet room and keep the phone close to the ukulele.\n" +
                    "\u2022 Press the chord, then strum all four strings together and let them ring.\n" +
                    "\u2022 Green = that string sounds right. Red = wrong fret or not ringing. Fix it and strum again.\n" +
                    "\u2022 When two strings sound the same note (or an octave apart) the app can't tell which one made it, " +
                    "so it may accept a muted string there.\n" +
                    "\u2022 The screen stays on while the app is open."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showChordList() {
        val labels = Array(cards.size) { i ->
            val c = cards[i]
            var t = (if (isLearned(c)) "\u2713  " else "      ") + c.title
            if (c.aliases.isNotEmpty()) t += "  /  " + c.aliases.take(2).joinToString(" / ")
            t + "     L" + c.level
        }
        AlertDialog.Builder(this)
            .setTitle("All chords \u2013 easiest first")
            .setItems(labels) { _, which ->
                val p = order.indexOf(which)
                pos = if (p < 0) 0 else p
                showCurrent()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showTuningDialog(first: Boolean) {
        val labels = ArrayList<String>()
        for (t in Tunings.PRESETS) labels.add(t.label)
        labels.add("Custom\u2026")
        var checked = Tunings.PRESETS.indexOfFirst { it.midi.contentEquals(tuning) }
        if (checked < 0) checked = labels.size - 1
        val b = AlertDialog.Builder(this)
            .setTitle("Ukulele tuning")
            .setSingleChoiceItems(labels.toTypedArray(), checked) { _, which -> checked = which }
            .setPositiveButton("OK") { _, _ ->
                if (checked == labels.size - 1) showCustomTuningDialog(first)
                else applyTuning(Tunings.PRESETS[checked].midi.clone())
            }
        if (first) b.setCancelable(false) else b.setNegativeButton("Cancel", null)
        b.show()
    }

    private fun showCustomTuningDialog(first: Boolean) {
        val noteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val octaves = arrayOf("1", "2", "3", "4", "5", "6")
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(8), dp(20), dp(8))
        val noteSp = ArrayList<Spinner>()
        val octSp = ArrayList<Spinner>()
        for (i in 0 until 4) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val label = TextView(this)
            label.text = "String " + (4 - i)
            label.setTextColor(Pal.TEXT)
            label.textSize = 16f
            row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
            val ns = Spinner(this)
            ns.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, noteNames)
            val os = Spinner(this)
            os.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, octaves)
            val m = tuning[i]
            ns.setSelection(m % 12)
            os.setSelection((m / 12 - 2).coerceIn(0, 5))
            row.addView(ns, LinearLayout.LayoutParams(WRAP, WRAP))
            row.addView(os, LinearLayout.LayoutParams(WRAP, WRAP))
            col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            noteSp.add(ns)
            octSp.add(os)
        }
        AlertDialog.Builder(this)
            .setTitle("Custom tuning (string 4 \u2192 string 1)")
            .setView(col)
            .setCancelable(false)
            .setPositiveButton("OK") { _, _ ->
                val m = IntArray(4) { (octSp[it].selectedItemPosition + 2) * 12 + noteSp[it].selectedItemPosition }
                applyTuning(m)
            }
            .setNegativeButton("Back") { _, _ -> showTuningDialog(first) }
            .show()
    }

    private fun applyTuning(newTuning: IntArray) {
        stopListening()
        tuning = newTuning
        prefs.edit().putString("tuning", Tunings.key(tuning)).apply()
        loadLearned()
        rebuild()
        ready = true
        ensureListening()
    }
}
