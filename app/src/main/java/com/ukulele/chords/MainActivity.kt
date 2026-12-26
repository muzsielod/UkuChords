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
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Random

class MainActivity : Activity(), StrumListener.Callback, ProgressionView.Listener {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val REQ_MIC = 17
    private val MODE_CHORDS = 0
    private val MODE_PROGS = 1
    private val MODE_PICKING = 2
    private val MODE_STRUMMING = 3
    private val MODE_TUNER = 4
    private val MODE_RECOGNIZER = 5
    private val MODE_PLAY = 6

    private lateinit var prefs: SharedPreferences
    private var tuning: IntArray = Tunings.PRESETS[0].midi.clone()
    private var listener: StrumListener? = null
    private var ready = false
    private var micAsked = false
    private val rnd = Random()
    private var mode = MODE_CHORDS
    private var playSession: PlaySession? = null
    private var playSelected = HashSet<String>()
    private var playLearnedOnly = false
    private var playRandom = true
    private var playNotesMode = false
    private var playDifficulty = PlayDifficulty.BEGINNER
    private var playLastFrameChord: String? = null
    private var playTickAt = 0L
    private var showUnlearnedOnly = false

    // Chords tab
    private var cards: List<Chord> = emptyList()
    private var order = IntArray(0)
    private var pos = 0
    private val chordHistory = ArrayList<Int>()
    private var chordHistoryIndex = -1
    private val learned = HashSet<String>()

    // Progressions tab
    private var progs: List<Progression> = emptyList()
    private var progOrder = IntArray(0)
    private var progPos = 0
    private var session: ProgressionSession? = null   // where the player is in the current progression
    private val progDone = HashSet<String>()
    private var progLearnedOnly = false

    // Pattern exercise state
    private var pickingPos = 0
    private var strummingPos = 0
    private var patternProgress = 0
    private var patternFailed = false
    private val pickingDone = HashSet<String>()
    private val strummingDone = HashSet<String>()
    private val metronomeHandler = Handler(Looper.getMainLooper())
    private var metronomeRunning = false
    private var metronomeSlot = 0
    private val metronomeTick = object : Runnable {
        override fun run() {
            if (!metronomeRunning || !isPatternMode()) return
            val pattern = currentPattern()
            if (pattern == null) {
                stopMetronome()
                return
            }
            patternView.setActiveSlot(metronomeSlot)
            metronomeSlot = (metronomeSlot + 1) % pattern.symbols.size
            metronomeHandler.postDelayed(this, pattern.stepDurationMs.toLong().coerceAtLeast(1L))
        }
    }

    // shared views
    private lateinit var root: LinearLayout
    private lateinit var tabsRow: LinearLayout
    private lateinit var tabsScroll: HorizontalScrollView
    private lateinit var tabChords: Button
    private lateinit var tabProgs: Button
    private lateinit var tabPicking: Button
    private lateinit var tabStrumming: Button
    private lateinit var tabTuner: Button
    private lateinit var tabRecognizer: Button
    private lateinit var tabPlay: Button
    private lateinit var toolsRow: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var progressView: TextView
    private lateinit var listBtn: Button
    private lateinit var menuBtn: Button
    private lateinit var hintView: TextView
    private lateinit var meter: MeterView
    private lateinit var toolPanel: LinearLayout
    private lateinit var toolHeader: LinearLayout
    private lateinit var toolTitle: TextView
    private lateinit var toolSubtitle: TextView
    private lateinit var toolReadout: TextView
    private lateinit var toolGauge: TunerGaugeView
    private lateinit var toolChordBoard: FretboardView
    private var stableChordName: String? = null
    private var pendingChordName: String? = null
    private var pendingChordFrames = 0
    private var stableDetectedNotes: List<Int> = emptyList()
    private var pendingDetectedNotes: List<Int> = emptyList()
    private var pendingDetectedFrames = 0
    private var pendingNoChordFrames = 0
    private var pendingTunerMidi: Int? = null
    private var pendingTunerFrames = 0
    private var stableTunerMidi: Int? = null
    private var smoothedTunerCents = 0.0
    private var lastTunerSignalAt = 0L
    private lateinit var toolProgress: RunnerLaneView
    private lateinit var toolActions: LinearLayout
    private lateinit var playStartBtn: Button
    private lateinit var playSelectBtn: Button
    private lateinit var playRandomBtn: Button
    private lateinit var playTypeBtn: Button

    // Chords tab views
    private lateinit var board: FretboardView
    private lateinit var boardCard: FrameLayout
    private lateinit var header: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var subView: TextView
    private lateinit var levelView: TextView
    private lateinit var learnedBar: LinearLayout
    private lateinit var buttons: LinearLayout
    private lateinit var learnedBtn: Button
    private lateinit var backBtn: Button
    private lateinit var nextBtn: Button

    // Progressions tab views
    private lateinit var progView: ProgressionView
    private lateinit var progCard: FrameLayout
    private lateinit var progHeader: LinearLayout
    private lateinit var progLevelView: TextView
    private lateinit var progTitleView: TextView
    private lateinit var progSubView: TextView
    private lateinit var progButtons: LinearLayout
    private lateinit var restartBtn: Button
    private lateinit var skipBtn: Button
    private lateinit var progNextBtn: Button

    // Pattern tabs
    private lateinit var patternView: PatternGridView
    private lateinit var patternCard: FrameLayout
    private lateinit var patternHeader: LinearLayout
    private lateinit var patternLevelView: TextView
    private lateinit var patternTitleView: TextView
    private lateinit var patternSubView: TextView
    private lateinit var patternMetronomeBtn: Button

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The player has both hands on the ukulele: never let the screen dim or lock while the app is open.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("ukulele", MODE_PRIVATE)
        mode = prefs.getInt("mode", MODE_CHORDS).coerceIn(MODE_CHORDS, MODE_PLAY)
        progLearnedOnly = prefs.getBoolean("prog_learned_only", false)
        playLearnedOnly = prefs.getBoolean("play_learned_only", false)
        showUnlearnedOnly = prefs.getBoolean("show_unlearned_only", false)
        buildViews()
        applyLayout()
        setContentView(root)

        val saved = Tunings.parse(prefs.getString("tuning", null))
        if (saved != null) {
            tuning = saved
            loadLearned()
            loadProgDone()
            loadPatternDone()
            if (isPatternMode()) setPatternPosition(firstUnfinishedPattern())
            rebuildAll()
            ready = true
        } else {
            // First start: pick the tuning (standard is preselected). Listening starts after that.
            rebuildAll()
            showTuningDialog(true)
        }
    }

    override fun onResume() {
        super.onResume()
        if (ready) ensureListening()
    }

    override fun onPause() {
        stopPlayClock()
        stopMetronome()
        stopListening()
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyLayout()
        board.invalidate()
        progView.invalidate()
        patternView.invalidate()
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
        b.minWidth = 0
        b.minimumWidth = 0
        b.minHeight = dp(minHeightDp)
        b.minimumHeight = dp(minHeightDp)
        b.setPadding(dp(12), 0, dp(12), 0)
    }

    private fun smallText(sizeSp: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(this)
        t.setTextColor(color)
        t.textSize = sizeSp
        t.gravity = Gravity.CENTER
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun threeButtons(a: Button, b: Button, c: Button): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for ((i, btn) in listOf(a, b, c).withIndex()) {
            val lp = LinearLayout.LayoutParams(0, WRAP, 1f)
            if (i > 0) lp.leftMargin = dp(8)
            row.addView(btn, lp)
        }
        return row
    }

    private fun buildViews() {
        root = LinearLayout(this)
        root.setBackgroundColor(Pal.BG)
        root.setPadding(dp(14), dp(10), dp(14), dp(12))

        // tabs
        tabChords = Button(this)
        tabChords.text = "Chords"
        tabChords.setOnClickListener { switchMode(MODE_CHORDS) }
        tabProgs = Button(this)
        tabProgs.text = "Progressions"
        tabProgs.setOnClickListener { switchMode(MODE_PROGS) }
        tabPicking = Button(this)
        tabPicking.text = "Picking"
        tabPicking.setOnClickListener { switchMode(MODE_PICKING) }
        tabStrumming = Button(this)
        tabStrumming.text = "Strumming"
        tabStrumming.setOnClickListener { switchMode(MODE_STRUMMING) }
        tabTuner = Button(this).apply { text = "Tuner"; setOnClickListener { switchMode(MODE_TUNER) } }
        tabRecognizer = Button(this).apply { text = "Recognize"; setOnClickListener { switchMode(MODE_RECOGNIZER) } }
        tabPlay = Button(this).apply { text = "Play"; setOnClickListener { switchMode(MODE_PLAY) } }
        tabsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val tabButtons = listOf(tabChords, tabTuner, tabProgs, tabPicking, tabStrumming, tabRecognizer, tabPlay)
        for ((i, tab) in tabButtons.withIndex()) {
            val lp = LinearLayout.LayoutParams(WRAP, WRAP)
            if (i > 0) lp.leftMargin = dp(5)
            tab.minWidth = dp(72)
            tabsRow.addView(tab, lp)
        }
        tabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(tabsRow, FrameLayout.LayoutParams(WRAP, WRAP))
        }
        toolsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        // top bar
        progressView = TextView(this)
        progressView.setTextColor(Pal.MUTED)
        progressView.textSize = 14f
        progressView.gravity = Gravity.CENTER_VERTICAL
        listBtn = Button(this)
        listBtn.text = "List"
        styleButton(listBtn, Pal.PANEL2, 14f, 38)
        listBtn.setOnClickListener {
            when (mode) {
                MODE_PROGS -> showProgList()
                MODE_PICKING, MODE_STRUMMING -> showPatternList()
                else -> showChordList()
            }
        }
        menuBtn = Button(this)
        menuBtn.text = "Settings"
        styleButton(menuBtn, Pal.PANEL2, 14f, 38)
        menuBtn.setOnClickListener { showMenu() }
        topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBar.addView(progressView, LinearLayout.LayoutParams(0, WRAP, 1f))
        topBar.addView(listBtn, LinearLayout.LayoutParams(WRAP, WRAP))
        val gap = LinearLayout.LayoutParams(WRAP, WRAP)
        gap.leftMargin = dp(8)
        topBar.addView(menuBtn, gap)

        // feedback (shared by both tabs)
        hintView = TextView(this)
        hintView.setTextColor(Pal.TEXT)
        hintView.textSize = 16f
        hintView.gravity = Gravity.CENTER
        // Keep the feedback area at a constant height so longer error messages
        // cannot take vertical space away from the fretboard.
        hintView.minLines = 3
        hintView.maxLines = 3
        hintView.ellipsize = android.text.TextUtils.TruncateAt.END
        hintView.setOnClickListener { onHintTapped() }
        meter = MeterView(this)
        toolTitle = smallText(32f, Pal.TEXT, true)
        toolSubtitle = smallText(14f, Pal.MUTED, false)
        toolReadout = smallText(23f, Pal.ACCENT, true)
        toolReadout.minLines = 2
        toolReadout.maxLines = 5
        toolGauge = TunerGaugeView(this)
        toolChordBoard = FretboardView(this)
        toolProgress = RunnerLaneView(this)
        toolHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(toolTitle, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(toolSubtitle, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        toolPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(10), dp(18), dp(12))
            background = rounded(Pal.PANEL, 22)
            addView(toolReadout, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(toolGauge, LinearLayout.LayoutParams(MATCH, dp(132)))
            addView(toolChordBoard, LinearLayout.LayoutParams(MATCH, dp(188)))
            addView(toolProgress, LinearLayout.LayoutParams(MATCH, dp(82)))
        }
        playSelectBtn = Button(this).apply { text = if (playLearnedOnly) "Learned" else "Chord set"; styleButton(this, Pal.PANEL2, 13f, 44); setOnClickListener { choosePlayChordMode() } }
        playRandomBtn = Button(this).apply { text = "Shuffle"; styleButton(this, Pal.PANEL2, 13f, 44); setOnClickListener { playRandom = !playRandom; text = if (playRandom) "Shuffle" else "In order" } }
        playTypeBtn = Button(this).apply { text = "Chords"; styleButton(this, Pal.PANEL2, 12f, 44); setOnClickListener { stopPlayClock(); playSession = null; playNotesMode = !playNotesMode; text = if (playNotesMode) "Notes" else "Chords"; playSelectBtn.visibility = if (playNotesMode) View.GONE else View.VISIBLE; updatePlayDisplay("Press Start. Play the target before it reaches FINISH.") } }
        playStartBtn = Button(this).apply { text = "Start"; styleButton(this, Pal.ACCENT, 13f, 44); setOnClickListener { startPlayGame() } }
        toolActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for ((i, button) in listOf(playSelectBtn, playRandomBtn, playTypeBtn, playStartBtn).withIndex()) {
                val lp = LinearLayout.LayoutParams(0, WRAP, 1f)
                if (i > 0) lp.leftMargin = dp(4)
                addView(button, lp)
            }
        }

        // Chords tab
        board = FretboardView(this)
        boardCard = FrameLayout(this)
        boardCard.background = rounded(Pal.PANEL, 22)
        boardCard.setPadding(dp(8), dp(8), dp(8), dp(8))
        boardCard.addView(board, FrameLayout.LayoutParams(MATCH, MATCH))

        titleView = smallText(44f, Pal.TEXT, true)
        titleView.includeFontPadding = false
        titleView.isSingleLine = true
        titleView.maxLines = 1
        titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        subView = smallText(14f, Pal.MUTED, false)
        subView.includeFontPadding = false
        subView.isSingleLine = true
        subView.maxLines = 1
        subView.ellipsize = android.text.TextUtils.TruncateAt.END
        levelView = smallText(13f, Pal.ACCENT, true)
        header = LinearLayout(this)
        header.orientation = LinearLayout.VERTICAL
        header.gravity = Gravity.CENTER_HORIZONTAL
        header.addView(levelView, LinearLayout.LayoutParams(MATCH, WRAP))
        header.addView(titleView, LinearLayout.LayoutParams(MATCH, WRAP))
        header.addView(subView, LinearLayout.LayoutParams(MATCH, WRAP))

        learnedBtn = Button(this)
        learnedBtn.setOnClickListener { toggleLearned() }
        styleButton(learnedBtn, Pal.PANEL2, 12f, 34)
        learnedBtn.setPadding(dp(8), 0, dp(8), 0)
        learnedBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            addView(learnedBtn, LinearLayout.LayoutParams(WRAP, dp(36)))
        }

        backBtn = Button(this)
        backBtn.text = "\u2190  Back"
        styleButton(backBtn, Pal.PANEL2, 16f, 52)
        backBtn.setOnClickListener { goPrevious() }

        nextBtn = Button(this)
        nextBtn.text = "Next  \u2192"
        styleButton(nextBtn, Pal.ACCENT, 16f, 52)
        nextBtn.setOnClickListener { goNext() }

        buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val lp1 = LinearLayout.LayoutParams(0, WRAP, 1f)
        lp1.rightMargin = dp(6)
        val lp2 = LinearLayout.LayoutParams(0, WRAP, 1f)
        lp2.leftMargin = dp(6)
        buttons.addView(backBtn, lp1)
        buttons.addView(nextBtn, lp2)

        // Progressions tab
        progView = ProgressionView(this)
        progView.listener = this
        progCard = FrameLayout(this)
        progCard.background = rounded(Pal.PANEL, 22)
        progCard.setPadding(dp(8), dp(8), dp(8), dp(8))
        progCard.addView(progView, FrameLayout.LayoutParams(MATCH, MATCH))

        progLevelView = smallText(13f, Pal.ACCENT, true)
        progTitleView = smallText(28f, Pal.TEXT, true)
        progSubView = smallText(15f, Pal.MUTED, false)
        progHeader = LinearLayout(this)
        progHeader.orientation = LinearLayout.VERTICAL
        progHeader.gravity = Gravity.CENTER_HORIZONTAL
        progHeader.addView(progLevelView, LinearLayout.LayoutParams(MATCH, WRAP))
        progHeader.addView(progTitleView, LinearLayout.LayoutParams(MATCH, WRAP))
        progHeader.addView(progSubView, LinearLayout.LayoutParams(MATCH, WRAP))

        restartBtn = Button(this)
        restartBtn.text = "Restart"
        styleButton(restartBtn, Pal.PANEL2, 16f, 56)
        restartBtn.setOnClickListener { progRestart() }
        skipBtn = Button(this)
        skipBtn.text = "Skip chord"
        styleButton(skipBtn, Pal.PANEL2, 16f, 56)
        skipBtn.setOnClickListener { progSkip() }
        progNextBtn = Button(this)
        progNextBtn.text = "Next  \u2192"
        styleButton(progNextBtn, Pal.ACCENT, 16f, 56)
        progNextBtn.setOnClickListener { progNext() }
        progButtons = threeButtons(restartBtn, skipBtn, progNextBtn)

        patternView = PatternGridView(this)
        patternCard = FrameLayout(this)
        patternCard.background = rounded(Pal.PANEL, 22)
        patternCard.setPadding(dp(10), dp(10), dp(10), dp(10))
        patternCard.addView(patternView, FrameLayout.LayoutParams(MATCH, MATCH))

        patternLevelView = smallText(13f, Pal.ACCENT, true)
        patternTitleView = smallText(30f, Pal.TEXT, true)
        patternTitleView.maxLines = 1
        patternTitleView.ellipsize = android.text.TextUtils.TruncateAt.END
        patternSubView = smallText(14f, Pal.MUTED, false)
        patternSubView.maxLines = 2
        patternSubView.ellipsize = android.text.TextUtils.TruncateAt.END
        val patternTitleRow = LinearLayout(this)
        patternTitleRow.orientation = LinearLayout.HORIZONTAL
        patternTitleRow.gravity = Gravity.CENTER_VERTICAL
        patternTitleRow.addView(patternTitleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        patternMetronomeBtn = Button(this)
        patternMetronomeBtn.text = "\u25B6 Rhythm"
        patternMetronomeBtn.contentDescription =
            "Start the silent rhythm guide. Each cell lights up on its beat, including rests."
        styleButton(patternMetronomeBtn, Pal.PANEL2, 13f, 38)
        patternMetronomeBtn.setOnClickListener {
            if (metronomeRunning) stopMetronome() else startMetronome()
        }
        val rhythmButtonLp = LinearLayout.LayoutParams(WRAP, dp(38))
        rhythmButtonLp.leftMargin = dp(8)
        patternTitleRow.addView(patternMetronomeBtn, rhythmButtonLp)
        patternHeader = LinearLayout(this)
        patternHeader.orientation = LinearLayout.VERTICAL
        patternHeader.gravity = Gravity.CENTER_HORIZONTAL
        patternHeader.addView(patternLevelView, LinearLayout.LayoutParams(MATCH, WRAP))
        patternHeader.addView(patternTitleRow, LinearLayout.LayoutParams(MATCH, WRAP))
        patternHeader.addView(patternSubView, LinearLayout.LayoutParams(MATCH, WRAP))

        restartBtn.setOnClickListener {
            if (isPatternMode()) previousPattern() else progRestart()
        }
        skipBtn.setOnClickListener {
            if (isPatternMode()) resetPatternAttempt() else progSkip()
        }
        progNextBtn.setOnClickListener {
            if (isPatternMode()) nextPattern() else progNext()
        }
    }

    private fun detach(v: View) {
        (v.parent as? ViewGroup)?.removeView(v)
    }

    private fun styleTabs() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val textSize = if (land) 10f else 11.5f
        val height = if (land) 36 else 40
        val horizontalPadding = dp(if (land) 3 else 12)
        val entries = listOf(
            tabChords to (mode == MODE_CHORDS),
            tabProgs to (mode == MODE_PROGS),
            tabPicking to (mode == MODE_PICKING),
            tabStrumming to (mode == MODE_STRUMMING),
            tabTuner to (mode == MODE_TUNER),
            tabRecognizer to (mode == MODE_RECOGNIZER),
            tabPlay to (mode == MODE_PLAY)
        )
        for ((button, selected) in entries) {
            styleButton(button, if (selected) Pal.ACCENT else Pal.PANEL2, textSize, height)
            button.setPadding(horizontalPadding, 0, horizontalPadding, 0)
        }
        val selectedTab = entries.first { it.second }.first
        tabsScroll.post {
            val target = (selectedTab.left - (tabsScroll.width - selectedTab.width) / 2).coerceAtLeast(0)
            tabsScroll.smoothScrollTo(target, 0)
        }
    }

    private fun isPatternMode(): Boolean =
        mode == MODE_PICKING || mode == MODE_STRUMMING

    private fun isToolMode(): Boolean = mode == MODE_TUNER || mode == MODE_RECOGNIZER || mode == MODE_PLAY

    /**
     * Portrait: tabs, header, big card, feedback and buttons stacked.
     * Landscape: the card (neck diagram / chord tiles) on the left, everything else on the right.
     */
    private fun applyLayout() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val pm = mode == MODE_PROGS
        val patternMode = isPatternMode()
        val toolMode = isToolMode()
        val hdr = when {
            toolMode -> toolHeader
            pm -> progHeader
            patternMode -> patternHeader
            else -> header
        }
        val card = when {
            toolMode -> toolPanel
            pm -> progCard
            patternMode -> patternCard
            else -> boardCard
        }
        val btns = when { toolMode -> toolActions; pm || patternMode -> progButtons; else -> buttons }
        detach(tabsScroll); detach(topBar); detach(header); detach(progHeader); detach(patternHeader); detach(toolHeader)
        detach(boardCard); detach(progCard); detach(patternCard); detach(toolPanel)
        detach(learnedBar); detach(hintView); detach(meter); detach(buttons); detach(progButtons); detach(toolActions)
        root.removeAllViews()
        listBtn.visibility = if (toolMode) View.GONE else View.VISIBLE
        hintView.visibility = if (toolMode) View.GONE else View.VISIBLE
        meter.visibility = if (toolMode) View.GONE else View.VISIBLE
        titleView.textSize = if (land) 38f else 44f
        progTitleView.textSize = if (land) 24f else 28f
        patternTitleView.textSize = if (land) 24f else 30f
        restartBtn.text = if (patternMode) "Back" else "Restart"
        skipBtn.text = if (patternMode) "Try again" else "Skip chord"
        progNextBtn.text = if (patternMode) "Next pattern" else "Next  →"
        val actionTextSize = if (land) 13f else 16f
        val actionHeight = if (land) 44 else 56
        styleButton(backBtn, Pal.PANEL2, actionTextSize, if (land) 44 else 52)
        styleButton(nextBtn, Pal.ACCENT, actionTextSize, if (land) 44 else 52)
        styleButton(restartBtn, Pal.PANEL2, actionTextSize, actionHeight)
        styleButton(skipBtn, Pal.PANEL2, actionTextSize, actionHeight)
        styleButton(progNextBtn, Pal.ACCENT, actionTextSize, actionHeight)
        if (!land) {
            root.orientation = LinearLayout.VERTICAL
            root.addView(tabsScroll, LinearLayout.LayoutParams(MATCH, WRAP))
            val tb = LinearLayout.LayoutParams(MATCH, WRAP)
            tb.topMargin = dp(8)
            root.addView(topBar, tb)
            root.addView(hdr, LinearLayout.LayoutParams(MATCH, WRAP))
            if (mode == MODE_CHORDS) {
                val learnedLp = LinearLayout.LayoutParams(MATCH, WRAP)
                learnedLp.topMargin = dp(2)
                root.addView(learnedBar, learnedLp)
            }
            val bp = LinearLayout.LayoutParams(MATCH, 0, 1f)
            bp.topMargin = dp(6); bp.bottomMargin = dp(8)
            root.addView(card, bp)
            root.addView(hintView, LinearLayout.LayoutParams(MATCH, WRAP))
            val mp = LinearLayout.LayoutParams(MATCH, dp(8))
            mp.topMargin = dp(8); mp.bottomMargin = dp(12)
            root.addView(meter, mp)
            root.addView(btns, LinearLayout.LayoutParams(MATCH, WRAP))
        } else {
            root.orientation = LinearLayout.HORIZONTAL
            val bp = LinearLayout.LayoutParams(0, MATCH, 1.25f)
            bp.rightMargin = dp(12)
            root.addView(card, bp)
            val side = LinearLayout(this)
            side.orientation = LinearLayout.VERTICAL
            side.addView(tabsScroll, LinearLayout.LayoutParams(MATCH, WRAP))
            val tb = LinearLayout.LayoutParams(MATCH, WRAP)
            tb.topMargin = dp(6)
            side.addView(topBar, tb)
            val hp = LinearLayout.LayoutParams(MATCH, WRAP)
            hp.topMargin = dp(4)
            side.addView(hdr, hp)
            if (mode == MODE_CHORDS) {
                val learnedLp = LinearLayout.LayoutParams(MATCH, WRAP)
                learnedLp.topMargin = dp(2)
                side.addView(learnedBar, learnedLp)
            }
            side.addView(hintView, LinearLayout.LayoutParams(MATCH, WRAP))
            val mp = LinearLayout.LayoutParams(MATCH, dp(8))
            mp.topMargin = dp(6); mp.bottomMargin = dp(10)
            side.addView(meter, mp)
            side.addView(btns, LinearLayout.LayoutParams(MATCH, WRAP))
            val scroll = ScrollView(this)
            scroll.isFillViewport = false
            scroll.isVerticalScrollBarEnabled = false
            scroll.addView(side, FrameLayout.LayoutParams(MATCH, WRAP))
            root.addView(scroll, LinearLayout.LayoutParams(0, MATCH, 1f))
        }
        styleTabs()
        styleLearnedButton()
    }

    private fun styleLearnedButton() {
        val l = cards.isNotEmpty() && isLearned(current())
        learnedBtn.text = if (l) "\u2713  Learned" else "Mark as learned"
        styleButton(learnedBtn, if (l) 0xFF1E9E57.toInt() else Pal.PANEL2, 12f, 34)
        learnedBtn.setPadding(dp(8), 0, dp(8), 0)
    }

    private fun switchMode(m: Int) {
        if (m == mode) return
        stopMetronome()
        if (mode == MODE_PLAY) stopPlayClock()
        mode = m
        prefs.edit().putInt("mode", m).apply()
        if (mode == MODE_PROGS && progs.isNotEmpty() && progLearnedOnly && !progVisible(curProg())) progPos = firstProg()
        if (isPatternMode()) {
            setPatternPosition(firstUnfinishedPattern())
            patternProgress = 0
            patternFailed = false
        }
        applyLayout()
        when (mode) {
            MODE_PROGS -> showProgression(false)
            MODE_PICKING, MODE_STRUMMING -> showPattern(true)
            MODE_TUNER, MODE_RECOGNIZER, MODE_PLAY -> showToolMode()
            else -> showCurrent()
        }
        syncListener()
    }

    // ------------------------------------------------------------------ pattern state

    private fun activePatterns(): List<PracticePattern> =
        PatternLibrary.forKind(if (mode == MODE_PICKING) PracticeKind.PICKING else PracticeKind.STRUMMING)

    private fun patternPosition(): Int =
        if (mode == MODE_PICKING) pickingPos else strummingPos

    private fun setPatternPosition(value: Int) {
        if (mode == MODE_PICKING) pickingPos = value else strummingPos = value
    }

    private fun currentPattern(): PracticePattern? {
        val list = activePatterns()
        if (list.isEmpty()) return null
        return list[patternPosition().coerceIn(0, list.lastIndex)]
    }

    private fun patternDoneSet(): HashSet<String> =
        if (mode == MODE_PICKING) pickingDone else strummingDone

    private fun patternStoreKey(pattern: PracticePattern): String =
        Tunings.key(tuning) + "/" + pattern.id

    private fun isPatternDone(pattern: PracticePattern): Boolean =
        patternDoneSet().contains(patternStoreKey(pattern))

    private fun loadPatternDone() {
        pickingDone.clear()
        strummingDone.clear()
        prefs.getStringSet("picking_done", null)?.let { pickingDone.addAll(it) }
        prefs.getStringSet("strumming_done", null)?.let { strummingDone.addAll(it) }
    }

    private fun savePatternDone() {
        prefs.edit()
            .putStringSet("picking_done", HashSet(pickingDone))
            .putStringSet("strumming_done", HashSet(strummingDone))
            .apply()
    }

    private fun firstUnfinishedPattern(): Int {
        val list = activePatterns()
        for (i in list.indices) if (!isPatternDone(list[i])) return i
        return 0
    }

    private fun setPatternHintIdle() {
        if (ready && !hasMic()) {
            setHint("Microphone is off — tap here to allow it. Tap Rhythm to see the beat guide.", Pal.MUTED)
        } else if (mode == MODE_PICKING) {
            setHint("Tap Rhythm to see each beat light up. Pluck the shown open string on its count.", Pal.MUTED)
        } else {
            setHint("Tap Rhythm to see each count and rest light up. Strum on D/U; skip the dots.", Pal.MUTED)
        }
    }

    private fun showPattern(reset: Boolean) {
        stopMetronome()
        val p = currentPattern() ?: return
        if (reset) {
            patternProgress = 0
            patternFailed = false
        }
        patternLevelView.text = "LEVEL ${p.level}  ·  " + when (p.level) {
            1 -> "BEGINNER"
            2 -> "EASY"
            3 -> "INTERMEDIATE"
            4 -> "ADVANCED"
            else -> "EXPERT"
        }
        patternTitleView.text = p.title
        patternSubView.text = if (p.kind == PracticeKind.PICKING) {
            "${p.bpm} BPM · P thumb / I index / M middle / A ring · Open strings · ${p.description}"
        } else {
            "${p.bpm} BPM · ${p.timeSignature} · ${p.eventCount} strokes · D = down, U = up · ${p.description}"
        }
        patternCard.contentDescription = "Level ${p.level}. ${p.title}. ${p.description}"
        patternView.setPattern(p, patternProgress, patternFailed, stringNames())
        refreshTopText()
        meter.clear()
        listener?.setPattern(p)
        setPatternHintIdle()
    }

    private fun resetPatternAttempt() {
        patternProgress = 0
        patternFailed = false
        currentPattern()?.let {
            patternView.setPattern(it, 0, false, stringNames())
            listener?.setPattern(it)
        }
        setPatternHintIdle()
    }

    private fun nextPattern() {
        val list = activePatterns()
        if (list.isEmpty()) return
        var p = patternPosition()
        for (step in 1..list.size) {
            p = (p + 1) % list.size
            if (!isPatternDone(list[p])) {
                setPatternPosition(p)
                showPattern(true)
                return
            }
        }
        setPatternPosition(0)
        showPattern(true)
        Toast.makeText(this, "You have completed every pattern in this tab. The first exercise is ready to practise again.", Toast.LENGTH_LONG).show()
    }

    private fun previousPattern() {
        val list = activePatterns()
        if (list.isEmpty()) return
        setPatternPosition((patternPosition() - 1 + list.size) % list.size)
        showPattern(true)
    }

    private fun startMetronome() {
        if (currentPattern() == null) return
        metronomeRunning = true
        metronomeSlot = 0
        patternMetronomeBtn.text = "\u25A0 Stop"
        patternMetronomeBtn.contentDescription = "Stop the silent rhythm guide."
        metronomeTick.run()
    }

    private fun stopMetronome() {
        metronomeRunning = false
        metronomeHandler.removeCallbacks(metronomeTick)
        if (::patternView.isInitialized) patternView.setActiveSlot(-1)
        if (::patternMetronomeBtn.isInitialized) {
            patternMetronomeBtn.text = "\u25B6 Rhythm"
            patternMetronomeBtn.contentDescription =
                "Start the silent rhythm guide. Each cell lights up on its beat, including rests."
        }
    }

    private fun showPatternList() {
        val list = activePatterns()
        if (list.isEmpty()) return
        val labels = Array(list.size) { i ->
            val p = list[i]
            val meter = if (p.kind == PracticeKind.STRUMMING) " · ${p.timeSignature}" else ""
            (if (isPatternDone(p)) "✓  " else "    ") + p.title +
                "    L${p.level}$meter · ${p.bpm} BPM"
        }
        AlertDialog.Builder(this)
            .setTitle(if (mode == MODE_PICKING) "Fingerpicking · easiest first" else "Strumming · easiest first")
            .setItems(labels) { _, which ->
                setPatternPosition(which)
                showPattern(true)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    // ------------------------------------------------------------------ shared state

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

    private fun loadProgDone() {
        progDone.clear()
        val s = prefs.getStringSet("prog_done", null)
        if (s != null) progDone.addAll(s)
    }

    private fun saveProgDone() {
        prefs.edit().putStringSet("prog_done", HashSet(progDone)).apply()
    }

    /** (Re)creates both lists and fresh random orders for the current tuning. */
    private fun rebuildAll() {
        cards = Chords.build(tuning)
        playSelected.retainAll(cards.map { it.title }.toSet())
        order = Chords.buildOrder(cards, rnd)
        pos = firstUnlearned()
        resetChordHistory()
        progs = Progressions.build(cards)
        progOrder = Progressions.buildOrder(progs, rnd)
        progPos = firstProg()
        showCurrent()
        showProgression(true)
        if (isPatternMode()) showPattern(true)
        if (isToolMode()) showToolMode()
    }

    private fun refreshTopText() {
        when (mode) {
            MODE_PROGS -> {
                var n = 0
                val tk = Tunings.key(tuning)
                for (p in progs) if (progDone.contains(p.id(tk))) n++
                progressView.text = "Completed $n / ${progs.size}"
            }
            MODE_PICKING, MODE_STRUMMING -> {
                val list = activePatterns()
                val done = list.count { isPatternDone(it) }
                progressView.text = "Completed $done / ${list.size}"
            }
            else -> {
                var n = 0
                for (c in cards) if (isLearned(c)) n++
                progressView.text = "Learned $n / ${cards.size}"
            }
        }
    }

    private fun expectedFrets(): IntArray {
        val s = session
        if (mode == MODE_PROGS && s != null) return s.chord().frets
        return current().frets
    }

    private fun syncListener() {
        val l = listener ?: return
        if (isPatternMode()) {
            l.setPitchMode(false)
            l.setPattern(currentPattern())
        } else {
            l.setPattern(null)
            if (isToolMode()) {
                l.setPitchMode(true)
                l.setTunerMode(mode == MODE_TUNER)
            } else {
                l.setPitchMode(false)
                l.setTunerMode(false)
                if (cards.isNotEmpty()) l.setChord(expectedFrets())
            }
        }
    }

    // ------------------------------------------------------------------ Chords tab

    private fun current(): Chord = cards[order[pos]]

    private fun firstUnlearned(): Int {
        for (p in order.indices) if (!isLearned(cards[order[p]])) return p
        return 0
    }

    private fun resetChordHistory() {
        chordHistory.clear()
        if (order.isNotEmpty()) chordHistory.add(pos)
        chordHistoryIndex = if (chordHistory.isEmpty()) -1 else 0
        updateChordNavigationButtons()
    }

    private fun recordChordPosition(position: Int) {
        while (chordHistory.size > chordHistoryIndex + 1) {
            chordHistory.removeAt(chordHistory.lastIndex)
        }
        if (chordHistoryIndex >= 0 && chordHistory[chordHistoryIndex] == position) {
            updateChordNavigationButtons()
            return
        }
        chordHistory.add(position)
        chordHistoryIndex = chordHistory.lastIndex
        updateChordNavigationButtons()
    }

    private fun updateChordNavigationButtons() {
        var previousIndex = chordHistoryIndex - 1
        var canGoBack = false
        while (previousIndex >= 0) {
            val historyPosition = chordHistory[previousIndex]
            val previousChord = cards[order[historyPosition]]
            if (!showUnlearnedOnly || !isLearned(previousChord)) {
                canGoBack = true
                break
            }
            previousIndex--
        }
        backBtn.isEnabled = canGoBack
        backBtn.alpha = if (canGoBack) 1f else 0.45f
    }

    private fun stringNames(): Array<String> = Array(4) { Notes.name(tuning[it]) }

    private fun showCurrent() {
        val c = current()
        board.setChord(c.frets, c.fingers, c.baseFret, stringNames())
        titleView.text = c.title
        var sub = c.longName
        if (c.aliases.isNotEmpty()) sub += " / also: " + c.aliases.joinToString(", ")
        subView.text = sub
        levelView.text = "LEVEL " + c.level + "  \u00B7  " + Chords.levelName(c.level).uppercase()
        styleLearnedButton()
        updateChordNavigationButtons()
        if (mode == MODE_CHORDS) {
            refreshTopText()
            meter.clear()
            syncListener()
            setHintIdle()
        }
    }

    private fun toggleLearned() {
        val k = learnedKey(current())
        if (!learned.remove(k)) learned.add(k)
        saveLearned()
        refreshTopText()
        styleLearnedButton()
    }

    private fun goPrevious() {
        while (chordHistoryIndex > 0) {
            chordHistoryIndex--
            pos = chordHistory[chordHistoryIndex]
            if (!showUnlearnedOnly || !isLearned(current())) {
                showCurrent()
                return
            }
        }
        updateChordNavigationButtons()
    }

    private fun goNext() {
        // If the player went Back, move forward through the visited history,
        // skipping chords that have since been marked as learned while filtering.
        while (chordHistoryIndex < chordHistory.lastIndex) {
            chordHistoryIndex++
            pos = chordHistory[chordHistoryIndex]
            if (!showUnlearnedOnly || !isLearned(current())) {
                showCurrent()
                return
            }
        }

        val n = order.size
        var p = pos
        for (step in 1..n) {
            p = (p + 1) % n
            if (!isLearned(cards[order[p]])) {
                pos = p
                recordChordPosition(pos)
                showCurrent()
                return
            }
        }
        Toast.makeText(this, "You have learned every chord! Reset progress in Settings to practise again.", Toast.LENGTH_LONG).show()
    }

    private fun setHintIdle() {
        board.setStatus(IntArray(4))
        if (ready && !hasMic()) {
            setHint("Microphone is off \u2014 tap here to allow it, so I can hear your ukulele.", Pal.MUTED)
        } else {
            setHint("Press the chord and strum all four strings.\nI'm listening\u2026", Pal.MUTED)
        }
    }

    private fun chordVerdict(v: Verdict) {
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

    // ------------------------------------------------------------------ Progressions tab

    private fun curProg(): Progression = progs[progOrder[progPos]]

    private fun progId(p: Progression): String = p.id(Tunings.key(tuning))

    private fun progVisible(p: Progression): Boolean {
        if (!progLearnedOnly) return true
        for (c in p.chords) if (!isLearned(c)) return false
        return true
    }

    /** First progression (in practice order) that is visible and not completed yet. */
    private fun firstProg(): Int {
        for (p in progOrder.indices) {
            val pr = progs[progOrder[p]]
            if (progVisible(pr) && !progDone.contains(progId(pr))) return p
        }
        for (p in progOrder.indices) if (progVisible(progs[progOrder[p]])) return p
        return 0
    }

    private fun showProgression(reset: Boolean) {
        if (progs.isEmpty()) return
        val p = curProg()
        val old = session
        if (reset || old == null || old.progression !== p) session = ProgressionSession(p)
        progLevelView.text = "LEVEL " + p.level + "  \u00B7  " + Chords.levelName(p.level).uppercase()
        progTitleView.text = "Key of " + p.keyName
        progSubView.text = p.numeralText
        refreshProgView()
        if (mode == MODE_PROGS) {
            refreshTopText()
            meter.clear()
            syncListener()
            setProgHint(null)
        }
    }

    private fun refreshProgView() {
        val s = session ?: return
        progView.setProgression(s.progression.chords, s.states, if (s.complete) -1 else s.cur)
    }

    private fun setProgHint(prefix: String?) {
        val s = session ?: return
        if (ready && !hasMic()) {
            setHint("Microphone is off \u2014 tap here to allow it, so I can hear your ukulele.", Pal.MUTED)
            return
        }
        if (s.complete) {
            setHint("\u2713  Progression complete!\nTap Next for a new one, or tap a chord to practise it again.", Pal.GREEN)
            return
        }
        val msg = "Chord " + (s.cur + 1) + " of " + s.states.size + ": " + s.chord().title +
            "\nPlay it and strum all four strings."
        if (prefix != null) setHint(prefix + "\n" + msg, Pal.GREEN) else setHint(msg, Pal.MUTED)
    }

    private fun progVerdict(v: Verdict) {
        val s = session ?: return
        if (s.complete) return
        if (v.unclear()) {
            setHint("I can't hear a clear chord \u2014 strum all four strings together.", Pal.MUTED)
            return
        }
        val name = s.chord().title
        when (s.judged(v.allOk())) {
            ProgressionSession.Result.FAILED -> {
                refreshProgView()
                setHint("\u2717  That didn't sound like $name \u2014 check your fingers and strum again.", Pal.RED)
            }
            ProgressionSession.Result.COMPLETED -> {
                progDone.add(progId(s.progression))
                saveProgDone()
                refreshTopText()
                refreshProgView()
                setProgHint(null)
            }
            ProgressionSession.Result.ADVANCED -> {
                syncListener()
                refreshProgView()
                setProgHint("\u2713  $name")
            }
            ProgressionSession.Result.IGNORED -> {
            }
        }
    }

    private fun progRestart() {
        val s = session ?: return
        s.restart()
        refreshProgView()
        syncListener()
        setProgHint(null)
    }

    private fun progSkip() {
        val s = session ?: return
        if (s.skip()) {
            syncListener()
            refreshProgView()
            setProgHint(null)
        }
    }

    private fun progNext() {
        val n = progOrder.size
        if (n == 0) return
        var p = progPos
        for (step in 1..n) {
            p = (p + 1) % n
            val pr = progs[progOrder[p]]
            if (progVisible(pr) && !progDone.contains(progId(pr))) {
                progPos = p
                showProgression(true)
                return
            }
        }
        val msg = if (progLearnedOnly) "No unfinished progression uses only your learned chords. Learn more chords or change the filter in Settings."
        else "You have completed every progression! Reset progress in Settings to practise again."
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    override fun onTileTapped(index: Int) {
        val s = session ?: return
        if (mode != MODE_PROGS) return
        s.tap(index)
        refreshProgView()
        syncListener()
        setProgHint(null)
    }

    // ------------------------------------------------------------------ feedback

    private fun setHint(text: String, color: Int) {
        hintView.text = text
        hintView.setTextColor(color)
    }

    override fun onLevel(level: Float) {
        meter.setLevel(level)
    }

    override fun onVerdict(v: Verdict) {
        if (isPatternMode() || isToolMode() || cards.isEmpty()) return
        // a verdict can arrive just after the chord on screen changed: ignore it if it was for another chord
        if (!v.frets.contentEquals(expectedFrets())) return
        if (mode == MODE_PROGS) progVerdict(v) else chordVerdict(v)
    }

    override fun onPatternFeedback(feedback: PatternFeedback) {
        if (!isPatternMode()) return
        val p = currentPattern() ?: return
        if (feedback.patternId != p.id) return
        patternProgress = feedback.progress
        patternFailed = !feedback.correct
        if (feedback.complete && feedback.correct) {
            stopMetronome()
            patternDoneSet().add(patternStoreKey(p))
            savePatternDone()
            patternProgress = feedback.total
            patternFailed = false
            refreshTopText()
        }
        patternView.setPattern(p, patternProgress, patternFailed, stringNames())
        setHint(feedback.message, if (feedback.correct) Pal.GREEN else Pal.RED)
    }

    override fun onPitchUpdate(frame: PitchFrame) {
        if (!isToolMode()) return
        when (mode) {
            MODE_TUNER -> {
                val now = SystemClock.elapsedRealtime()
                val candidate = frame.midi
                if (candidate != null && frame.rms >= 0.003) {
                    lastTunerSignalAt = now
                    if (candidate == pendingTunerMidi) pendingTunerFrames++ else {
                        pendingTunerMidi = candidate
                        pendingTunerFrames = 1
                    }
                    if (pendingTunerFrames >= 2) {
                        stableTunerMidi = candidate
                        smoothedTunerCents = if (pendingTunerFrames == 2) frame.cents.toDouble()
                            else smoothedTunerCents * 0.68 + frame.cents * 0.32
                    }
                } else {
                    pendingTunerFrames = 0
                    if (now - lastTunerSignalAt > 650L) stableTunerMidi = null
                }
                val note = stableTunerMidi
                val cents = if (note != null) smoothedTunerCents.toInt() else null
                toolGauge.setReading(note?.let { Notes.withOctave(it) }, cents, note != null)
                val shownFrequency = if (note != null) Notes.freq(note) * Math.pow(2.0, (cents ?: 0) / 1200.0) else 0.0
                toolReadout.text = if (note == null) "Play one string at a time" else
                    "${Notes.withOctave(note)}   ·   ${"%.1f".format(shownFrequency)} Hz\n${if ((cents ?: 0) > 0) "+" else ""}${cents ?: 0} cents"
                toolReadout.setTextColor(if (cents != null && kotlin.math.abs(cents) <= 5) Pal.GREEN else Pal.ACCENT)
            }
            MODE_RECOGNIZER -> {
                // Stabilize the complete note set independently of chord matching.
                // Only redraw after the same set appears in several consecutive frames;
                // never replace the board with transient FFT guesses on every callback.
                val notes = frame.detectedNotes.distinct().sorted()
                var notesChanged = false
                if (notes.isNotEmpty() && frame.rms >= 0.003) {
                    if (notes == pendingDetectedNotes) pendingDetectedFrames++ else {
                        pendingDetectedNotes = notes
                        pendingDetectedFrames = 1
                    }
                    if (pendingDetectedFrames >= 3 && notes != stableDetectedNotes) {
                        stableDetectedNotes = notes
                        notesChanged = true
                    }
                } else {
                    pendingDetectedFrames = 0
                }

                val candidate = frame.chordName?.takeIf { frame.chordConfidence >= 0.40 }
                if (candidate != null) {
                    pendingNoChordFrames = 0
                    if (candidate == pendingChordName) pendingChordFrames++ else {
                        pendingChordName = candidate
                        pendingChordFrames = 1
                    }
                    if (pendingChordFrames >= 3) {
                        if (stableChordName != candidate || notesChanged) {
                            stableChordName = candidate
                            showRecognizedChord(candidate, stableDetectedNotes)
                        }
                    }
                } else {
                    pendingChordName = null
                    pendingChordFrames = 0
                    pendingNoChordFrames++
                    // Ignore brief confidence dips. After a sustained unmatched
                    // interval, switch to the stable individual-note display once.
                    if (pendingNoChordFrames >= 8 && stableChordName != null) {
                        stableChordName = null
                        if (stableDetectedNotes.isNotEmpty()) showDetectedNotes(stableDetectedNotes)
                    } else if (stableChordName == null && notesChanged) {
                        showDetectedNotes(stableDetectedNotes)
                    }
                }
            }
            MODE_PLAY -> {
                if (playSession == null) return
                if (playNotesMode) {
                    val midi = frame.midi
                    val token = midi?.let { "note:$it" }
                    if (token == null) playLastFrameChord = null
                    else if (token != playLastFrameChord && kotlin.math.abs(frame.cents) <= 35) {
                        playLastFrameChord = token
                        val target = playSession?.snapshot()?.target?.title
                        if (playSession?.submitNote(midi) == true) updatePlayDisplay(playHitMessage(Notes.withOctave(midi)))
                        else if (target != null) updatePlayDisplay("Heard ${Notes.withOctave(midi)} — target is $target.")
                    }
                } else {
                    val name = frame.chordName
                    if (name == null) playLastFrameChord = null
                    else if (name != playLastFrameChord && frame.chordConfidence >= 0.52) {
                        playLastFrameChord = name
                        val target = playSession?.snapshot()?.target?.title
                        if (playSession?.submit(name) == true) updatePlayDisplay(playHitMessage(name))
                        else if (target != null) updatePlayDisplay("Heard $name — target is $target.")
                    }
                }
            }
        }
    }

    private fun showRecognizedChord(name: String, notes: List<Int>) {
        toolReadout.text = name
        toolReadout.setTextColor(Pal.ACCENT)
        // If the detected pitches map cleanly to the four strings, draw that
        // physical voicing instead of a generic library fingering. This prevents
        // e.g. a 7th-fret Em7 barre from being drawn as a 2nd-fret Em7 shape.
        val mapped = toolChordBoard.setDetectedNotes(notes, tuning, stringNames())
        if (!mapped) {
            val chord = cards.firstOrNull { it.title == name || it.aliases.contains(name) }
            if (chord != null) {
                toolChordBoard.setChord(chord.frets, chord.fingers, chord.baseFret, stringNames())
            }
        }
        toolChordBoard.visibility = View.VISIBLE
    }

    private fun showDetectedNotes(notes: List<Int>) {
        if (notes.isEmpty()) return
        val noteNames = notes.joinToString("  ") { Notes.withOctave(it) }
        toolReadout.text = "Detected notes\n$noteNames"
        toolReadout.setTextColor(Pal.TEXT)
        toolChordBoard.setDetectedNotes(notes, tuning, stringNames())
        toolChordBoard.visibility = View.VISIBLE
    }

    override fun onListenError(message: String) {
        listener = null
        if (isToolMode()) toolReadout.text = message else setHint(message, Pal.RED)
    }

    private fun showToolMode() {
        stopMetronome()
        toolReadout.setOnClickListener { onHintTapped() }
        progressView.text = if (mode == MODE_PLAY) "Practice game" else ""
        toolGauge.visibility = View.GONE
        toolChordBoard.visibility = View.GONE
        toolProgress.visibility = View.GONE
        // In Recognizer, let the fretboard occupy all remaining panel height,
        // just as the Chords learner's board fills its card. The portrait-sized
        // area also keeps FretboardView in its upright drawing mode.
        (toolChordBoard.layoutParams as LinearLayout.LayoutParams).also {
            it.height = if (mode == MODE_RECOGNIZER) 0 else dp(188)
            it.weight = if (mode == MODE_RECOGNIZER) 1f else 0f
            toolChordBoard.layoutParams = it
        }
        when (mode) {
            MODE_TUNER -> {
                toolTitle.text = "Tuner"
                toolSubtitle.text = "Play one open string at a time · ${Tunings.label(tuning)}"
                toolSubtitle.setOnClickListener(null)
                toolReadout.text = "Play one string at a time"
                toolActions.visibility = View.GONE
                toolChordBoard.visibility = View.GONE
                toolGauge.visibility = View.VISIBLE
                toolGauge.setReading(null, null, false)
                stableTunerMidi = null
                pendingTunerMidi = null
                pendingTunerFrames = 0
                lastTunerSignalAt = 0L
            }
            MODE_RECOGNIZER -> {
                toolTitle.text = "Chord recognizer"
                toolSubtitle.text = "Strum all four strings · notes remain visible for unrecognized voicings"
                toolSubtitle.setOnClickListener(null)
                toolReadout.text = "Waiting for notes…"
                toolActions.visibility = View.GONE
                stableChordName = null
                pendingChordName = null
                pendingChordFrames = 0
                stableDetectedNotes = emptyList()
                pendingDetectedNotes = emptyList()
                pendingDetectedFrames = 0
                pendingNoChordFrames = 0
            }
            MODE_PLAY -> {
                toolTitle.text = "Play"
                toolSubtitle.text = "${playDifficulty.label} · tap to change · hits speed up targets"
                toolSubtitle.setOnClickListener { choosePlayDifficulty() }
                toolActions.visibility = View.VISIBLE
                playTypeBtn.text = if (playNotesMode) "Notes" else "Chords"
                playSelectBtn.visibility = if (playNotesMode) View.GONE else View.VISIBLE
                toolProgress.visibility = View.VISIBLE
                updatePlayDisplay("Press Start. Play each note or chord before it reaches FINISH. Correct hits make the next target faster.")
            }
        }
        if (ready && !hasMic()) toolReadout.text = "Microphone permission required. Tap here to allow access."
    }

    private val playClock = object : Runnable {
        override fun run() {
            if (mode != MODE_PLAY) return
            val now = SystemClock.elapsedRealtime()
            val delta = ((now - playTickAt).coerceAtLeast(0L)) / 1000.0
            playTickAt = now
            val game = playSession ?: return
            val missed = game.tick(delta)
            updatePlayDisplay(if (missed) "Missed — keep going!" else null)
            if (!game.snapshot().finished) toolReadout.postDelayed(this, 50L)
            else updatePlayDisplay("Run complete!")
        }
    }

    private fun stopPlayClock() { toolReadout.removeCallbacks(playClock) }

    private fun choosePlayDifficulty() {
        val levels = PlayDifficulty.values()
        AlertDialog.Builder(this).setTitle("Game difficulty")
            .setSingleChoiceItems(levels.map { it.label }.toTypedArray(), levels.indexOf(playDifficulty)) { dialog, which ->
                playDifficulty = levels[which]
                toolSubtitle.text = "${playDifficulty.label} · tap to change · hits speed up targets"
                dialog.dismiss()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun startPlayGame() {
        if (cards.isEmpty()) return
        stopPlayClock()
        val learnedTitles = cards.filter { isLearned(it) }.map { it.title }.toSet()
        if (!playNotesMode && playLearnedOnly && learnedTitles.isEmpty()) {
            Toast.makeText(this, "No learned chords yet. Mark chords as learned in the Chords tab first.", Toast.LENGTH_LONG).show()
            return
        }
        playSession = PlaySession(cards, playSelected, playRandom, playDifficulty, playNotesMode, tuning,
            learnedTitles = learnedTitles, learnedOnly = playLearnedOnly && !playNotesMode)
        if (playSession?.snapshot()?.target == null) {
            playSession = null
            Toast.makeText(this, "No practice targets are available for this chord set and tuning.", Toast.LENGTH_LONG).show()
            return
        }
        playLastFrameChord = null
        playTickAt = SystemClock.elapsedRealtime()
        updatePlayDisplay("Go!")
        toolReadout.post(playClock)
    }

    private fun updatePlayDisplay(message: String?) {
        val game = playSession
        if (game == null) {
            toolReadout.text = message ?: "Press Start to begin."
            toolChordBoard.visibility = View.GONE
            return
        }
        val s = game.snapshot()
        if (s.finished) stopPlayClock()
        val target = s.target
        val instruction = if (playNotesMode) "Play this note before it reaches FINISH" else "Form this chord, then strum all four strings"
        val feedback = message?.let { "\n$it" } ?: ""
        toolReadout.text = if (s.finished) {
            "ROUND COMPLETE\nScore  ${s.score}   ·   Accuracy  ${s.accuracy}%\nBest streak  ${s.bestStreak}\n${when { s.accuracy >= 95 -> "GOLD PERFORMANCE 🏆"; s.accuracy >= 80 -> "SILVER PERFORMANCE ⭐"; s.accuracy >= 60 -> "BRONZE PERFORMANCE"; else -> "KEEP PRACTISING — YOU'LL GET THERE!" }}"
        } else {
            "${target?.title ?: "—"}\n$instruction\nScore  ${s.score}   ·   Streak  ${s.streak}   ·   x${s.comboMultiplier}   ·   Best  ${s.bestStreak}$feedback"
        }
        if (!playNotesMode && target?.chord != null) {
            val chord = target.chord
            toolChordBoard.setChord(chord.frets, chord.fingers, chord.baseFret, stringNames())
            toolChordBoard.visibility = View.VISIBLE
        } else toolChordBoard.visibility = View.GONE
        toolProgress.setTarget(target?.title ?: "—", s.progress, s.streak, s.comboMultiplier)
    }

    private fun playHitMessage(target: String): String {
        val s = playSession?.snapshot() ?: return "Correct — $target!"
        val timing = when {
            s.lastHitPoints >= 300 -> "PERFECT!"
            s.lastHitPoints >= 170 -> "GREAT!"
            else -> "NICE!"
        }
        val milestone = when (s.streak) {
            5 -> " · 5 IN A ROW!"
            10 -> " · ON FIRE!"
            15 -> " · UNSTOPPABLE!"
            else -> ""
        }
        return "$timing +${s.lastHitPoints} · x${s.comboMultiplier} combo$milestone"
    }

    private fun choosePlayChordMode() {
        val choices = arrayOf("All chords", "Only learned chords", "Choose a specific chord set…")
        AlertDialog.Builder(this).setTitle("Play targets")
            .setItems(choices) { _, which ->
                when (which) {
                    0 -> {
                        playLearnedOnly = false
                        playSelected.clear()
                        prefs.edit().putBoolean("play_learned_only", false).apply()
                        playSelectBtn.text = "All chords"
                    }
                    1 -> {
                        playLearnedOnly = true
                        playSelected.clear()
                        prefs.edit().putBoolean("play_learned_only", true).apply()
                        playSelectBtn.text = "Learned"
                    }
                    2 -> {
                        playLearnedOnly = false
                        prefs.edit().putBoolean("play_learned_only", false).apply()
                        playSelectBtn.text = "Chord set"
                        choosePlayChords()
                    }
                }
                stopPlayClock()
                playSession = null
                updatePlayDisplay("Play targets updated. Press Start.")
            }.setNegativeButton("Cancel", null).show()
    }

    private fun choosePlayChords() {
        if (cards.isEmpty()) return
        val labels = cards.map { it.title + " · " + it.longName }.toTypedArray()
        val checked = BooleanArray(cards.size) { playSelected.isEmpty() || playSelected.contains(cards[it].title) }
        AlertDialog.Builder(this).setTitle("Choose practice chords")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                if (isChecked) playSelected.add(cards[which].title) else playSelected.remove(cards[which].title)
            }
            .setPositiveButton("Done") { _, _ -> if (playSelected.isEmpty()) Toast.makeText(this, "No chords selected — the full chord library will be used.", Toast.LENGTH_SHORT).show() }.setNegativeButton("Cancel", null).show()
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
            when (mode) {
                MODE_PROGS -> setProgHint(null)
                MODE_PICKING, MODE_STRUMMING -> setPatternHintIdle()
                MODE_TUNER, MODE_RECOGNIZER, MODE_PLAY -> showToolMode()
                else -> setHintIdle()
            }
            if (!micAsked) askMic()
        }
    }

    private fun startListening() {
        if (listener != null) return
        val l = StrumListener(tuning, this)
        if (isPatternMode()) {
            l.setPattern(currentPattern())
        } else if (isToolMode()) {
            l.setPitchMode(true)
            l.setTunerMode(mode == MODE_TUNER)
        } else {
            l.setChord(expectedFrets())
        }
        listener = l
        l.start()
        when (mode) {
            MODE_PROGS -> setProgHint(null)
            MODE_PICKING, MODE_STRUMMING -> setPatternHintIdle()
            else -> setHintIdle()
        }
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
                if (isToolMode()) toolReadout.text = "Microphone permission was denied. Tap here to enable it."
                else setHint("Microphone permission was denied \u2014 tap here to allow it.", Pal.RED)
            }
        }
    }

    // ------------------------------------------------------------------ dialogs

    private fun showMenu() {
        val pm = mode == MODE_PROGS
        val patternMode = isPatternMode()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(8))
        }

        if (mode == MODE_CHORDS) {
            val unlearnedCheck = CheckBox(this).apply {
                text = "Show only unlearned chords"
                textSize = 15f
                setTextColor(Pal.TEXT)
                buttonTintList = ColorStateList.valueOf(Pal.ACCENT)
                isChecked = showUnlearnedOnly
            }
            unlearnedCheck.setOnCheckedChangeListener { _, checked ->
                showUnlearnedOnly = checked
                prefs.edit().putBoolean("show_unlearned_only", checked).apply()
                updateChordNavigationButtons()
            }
            content.addView(unlearnedCheck, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Tuning: " + Tunings.label(tuning))
            .setView(scroll)
            .setNegativeButton("Close", null)
            .create()

        fun addAction(label: String, action: () -> Unit) {
            val button = Button(this)
            button.text = label
            styleButton(button, Pal.PANEL2, 14f, 42)
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = dp(6)
            content.addView(button, lp)
            button.setOnClickListener {
                dialog.dismiss()
                action()
            }
        }

        addAction("Change tuning\u2026") { showTuningDialog(false) }
        if (!patternMode) addAction("Reshuffle order") { reshuffle() }
        if (patternMode) {
            addAction(if (mode == MODE_PICKING) "Reset fingerpicking progress" else "Reset strumming progress") {
                confirmResetPatternProgress()
            }
        } else {
            addAction(if (pm) "Reset completed progressions" else "Reset learned chords") { confirmReset() }
            if (pm) {
                addAction("Progressions use only learned chords: " + (if (progLearnedOnly) "ON" else "OFF")) {
                    toggleLearnedOnly()
                }
            }
        }
        addAction("Tips for best listening") { showTips() }
        dialog.show()
    }

    private fun reshuffle() {
        if (mode == MODE_PROGS) {
            progOrder = Progressions.buildOrder(progs, rnd)
            progPos = firstProg()
            showProgression(true)
        } else {
            order = Chords.buildOrder(cards, rnd)
            pos = firstUnlearned()
            resetChordHistory()
            showCurrent()
        }
    }

    private fun toggleLearnedOnly() {
        val want = !progLearnedOnly
        if (want) {
            var any = false
            progLearnedOnly = true
            for (i in progs.indices) if (progVisible(progs[i])) any = true
            if (!any) {
                progLearnedOnly = false
                Toast.makeText(this, "No progression uses only learned chords yet. Mark more chords as learned in the Chords tab first.", Toast.LENGTH_LONG).show()
                return
            }
        } else {
            progLearnedOnly = false
        }
        prefs.edit().putBoolean("prog_learned_only", progLearnedOnly).apply()
        progPos = firstProg()
        showProgression(true)
        Toast.makeText(this, if (progLearnedOnly) "Progressions now use only chords you marked as learned." else "Progressions now use all chords.", Toast.LENGTH_SHORT).show()
    }

    private fun confirmResetPatternProgress() {
        val picking = mode == MODE_PICKING
        val title = if (picking) "Reset fingerpicking progress?" else "Reset strumming progress?"
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage("Completed patterns in this tab will be marked as not completed for the current tuning.")
            .setPositiveButton("Reset") { _, _ ->
                val prefix = Tunings.key(tuning) + "/"
                val done = if (picking) pickingDone else strummingDone
                done.removeAll { it.startsWith(prefix) }
                savePatternDone()
                setPatternPosition(0)
                showPattern(true)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmReset() {
        val pm = mode == MODE_PROGS
        AlertDialog.Builder(this)
            .setTitle(if (pm) "Reset completed progressions?" else "Reset learned chords?")
            .setMessage(
                if (pm) "All progressions will be marked as not completed (for the current tuning)."
                else "All chords will be marked as not learned (for the current tuning)."
            )
            .setPositiveButton("Reset") { _, _ ->
                val prefix = Tunings.key(tuning) + "/"
                if (pm) {
                    progDone.removeAll { it.startsWith(prefix) }
                    saveProgDone()
                    progPos = firstProg()
                    showProgression(true)
                } else {
                    learned.removeAll { it.startsWith(prefix) }
                    saveLearned()
                    pos = firstUnlearned()
                    resetChordHistory()
                    showCurrent()
                }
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
                    "\u2022 Chords tab: green = that string sounds right, red = wrong fret or not ringing.\n" +
                    "\u2022 Progressions tab: play the highlighted chord. Its tile turns green when it sounds right and the " +
                    "next one is highlighted; red means try again. Tap a tile to jump to that chord, or use Skip chord.\n" +
                    "\u2022 Picking tab: P/I/M/A mean thumb/index/middle/ring. Follow the finger cue and matching string number.\n" +
                    "\u2022 Strumming tab: D means down, U means up, and the meter/count cues show the rhythm. The microphone checks stroke count and timing, " +
                    "but cannot reliably identify physical stroke direction.\n" +
                    "\u2022 When two strings sound the same note (or an octave apart) the app can't tell which one made it, " +
                    "so it may accept a muted string there.\n" +
                    "\u2022 The screen stays on while the app is open."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showChordList() {
        val visibleCards = cards.indices.filter { index ->
            !showUnlearnedOnly || !isLearned(cards[index])
        }
        if (visibleCards.isEmpty()) {
            Toast.makeText(this, "Every chord is marked as learned.", Toast.LENGTH_LONG).show()
            return
        }
        val labels = Array(visibleCards.size) { row ->
            val c = cards[visibleCards[row]]
            var t = (if (isLearned(c)) "\u2713  " else "      ") + c.title
            if (c.aliases.isNotEmpty()) t += "  /  " + c.aliases.take(2).joinToString(" / ")
            t + "     L" + c.level
        }
        AlertDialog.Builder(this)
            .setTitle(if (showUnlearnedOnly) "Unlearned chords" else "All chords \u2013 easiest first")
            .setItems(labels) { _, which ->
                val cardIndex = visibleCards[which]
                val p = order.indexOf(cardIndex)
                pos = if (p < 0) 0 else p
                recordChordPosition(pos)
                showCurrent()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showProgList() {
        val idx = ArrayList<Int>()
        for (i in progs.indices) if (progVisible(progs[i])) idx.add(i)
        val tk = Tunings.key(tuning)
        val labels = Array(idx.size) { k ->
            val p = progs[idx[k]]
            (if (progDone.contains(p.id(tk))) "\u2713  " else "      ") + p.chordText + "     L" + p.level
        }
        AlertDialog.Builder(this)
            .setTitle("All progressions \u2013 easiest first")
            .setItems(labels) { _, which ->
                val p = progOrder.indexOf(idx[which])
                progPos = if (p < 0) 0 else p
                showProgression(true)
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
        loadProgDone()
        loadPatternDone()
        rebuildAll()
        ready = true
        ensureListening()
    }
}
