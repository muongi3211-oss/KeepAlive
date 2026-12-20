package com.kinh.gmsprotect

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ActivityLogActivity : Activity() {
    private data class LogEntry(
        val code: String,
        val kind: String,
        val detail: String,
        val count: Int,
        val lastMs: Long
    )

    private var entries: LinearLayout? = null
    private var filters: LinearLayout? = null
    private var scroll: ScrollView? = null
    private var selectedFilter = 0

    private fun dp(value: Int): Int = UiKit.dp(this, value)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            UiKit.BG
        } else {
            UiKit.PRIMARY_DARK
        }
        window.navigationBarColor = UiKit.SURFACE

        var flags = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = flags
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (entries != null) refresh(true)
    }

    private fun buildScreen() {
        val frame = FrameLayout(this).apply {
            setBackgroundColor(UiKit.BG)
        }

        scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        UiKit.applyBottomSystemInset(page)

        val currentScroll = scroll ?: return
        currentScroll.addView(page, FrameLayout.LayoutParams(-1, -2))
        frame.addView(currentScroll, FrameLayout.LayoutParams(-1, -1))

        SettingsMotion.collapsingBar(
            this, frame, currentScroll,
            getString(R.string.gamewatch_logs)
        ) { finish() }
        setContentView(frame)

        SettingsMotion.largeTitle(this, page, getString(R.string.gamewatch_logs))
        val intro = UiKit.muted(this, getString(R.string.activity_log_intro_v2), 13.5f).apply {
            setPadding(dp(20), 0, dp(20), dp(14))
        }
        page.addView(intro, LinearLayout.LayoutParams(-1, -2))

        filters = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(20), dp(1), dp(12), dp(8))
        }
        page.addView(filters, LinearLayout.LayoutParams(-1, -2))
        updateFilters()

        entries = SettingsListUi.group(this)
        page.addView(entries, LinearLayout.LayoutParams(-1, -2))

        page.addView(
            SettingsListUi.heading(this, getString(R.string.activity_log_actions)),
            LinearLayout.LayoutParams(-1, -2)
        )

        val actions = SettingsListUi.group(this)
        SettingsListUi.row(
            this, actions, R.drawable.sg_ic_history,
            getString(R.string.activity_log_copy_technical), null, null,
            SettingsListUi.NEUTRAL
        ) { copyTechnical() }

        SettingsListUi.row(
            this, actions, R.drawable.sg_ic_check,
            getString(R.string.activity_log_refresh), null, null,
            SettingsListUi.NEUTRAL
        ) { refresh(false) }

        page.addView(actions, LinearLayout.LayoutParams(-1, -2))

        refresh(false)
        page.post { SettingsMotion.enter(entries) }
    }

    private fun pill(selected: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            setColor(if (selected) 0xFFE4EAEE.toInt() else UiKit.BG)
            cornerRadius = dp(18).toFloat()
            if (!selected) {
                setStroke(dp(1), UiKit.BORDER)
            }
        }
    }

    private fun updateFilters() {
        val currentFilters = filters ?: return
        currentFilters.removeAllViews()
        val labels = intArrayOf(
            R.string.activity_log_all,
            R.string.activity_log_important,
            R.string.activity_log_errors
        )

        for (i in labels.indices) {
            val filter = i
            val chip = TextView(this).apply {
                setText(labels[i])
                textSize = 13f
                setTypeface(null, if (i == selectedFilter) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (i == selectedFilter) UiKit.TEXT else UiKit.MUTED)
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(7), dp(14), dp(7))
                background = pill(i == selectedFilter)
                setOnClickListener {
                    if (selectedFilter == filter) return@setOnClickListener
                    selectedFilter = filter
                    updateFilters()
                    refresh(false)
                }
            }

            val p = LinearLayout.LayoutParams(-2, dp(35)).apply {
                rightMargin = dp(8)
            }
            currentFilters.addView(chip, p)
        }
    }

    private fun visible(entry: LogEntry): Boolean {
        return when (selectedFilter) {
            0 -> true
            2 -> entry.kind == "error" || entry.kind == "warning"
            else -> entry.kind != "info"
        }
    }

    private fun loadEntries(): List<LogEntry> {
        val list = mutableListOf<LogEntry>()
        val now = System.currentTimeMillis()
        val milletPresent = MilletNoRestrict.containsGms(this)
        val playPresent = MilletNoRestrict.containsPlayStore(this)
        val selfPresent = MilletNoRestrict.containsSelf(this)

        list.add(
            LogEntry(
                code = if (milletPresent && playPresent && selfPresent) "millet_repaired" else "millet_error",
                kind = if (milletPresent && playPresent && selfPresent) "success" else "error",
                detail = "gms=$milletPresent, play=$playPresent, self=$selfPresent",
                count = 1,
                lastMs = now
            )
        )

        if (MilletWatchScheduler.isSupported()) {
            val scheduled = MilletWatchScheduler.isScheduled(this)
            list.add(
                LogEntry(
                    code = if (scheduled) "watch_registered" else "watch_error",
                    kind = if (scheduled) "info" else "warning",
                    detail = "jobId=${MilletWatchScheduler.jobId()} scheduled=$scheduled",
                    count = 1,
                    lastMs = now
                )
            )
        }
        return list
    }

    private fun refresh(preserveScroll: Boolean) {
        val currentEntries = entries ?: return
        val currentScroll = scroll
        val offset = if (preserveScroll && currentScroll != null) currentScroll.scrollY else 0
        currentEntries.removeAllViews()

        val data = loadEntries()
        val dayFmt = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        var lastDay: String? = null
        var shown = 0

        for (entry in data) {
            if (!visible(entry)) continue
            val day = dayFmt.format(Date(entry.lastMs))
            if (day != lastDay) {
                lastDay = day
                currentEntries.addView(
                    SettingsListUi.heading(this, day),
                    LinearLayout.LayoutParams(-1, -2)
                )
            }
            appendEvent(entry, timeFmt.format(Date(entry.lastMs)))
            shown++
        }

        if (shown == 0) {
            val empty = UiKit.muted(this, getString(R.string.activity_log_empty), 14f).apply {
                setPadding(dp(70), dp(18), dp(20), dp(22))
            }
            currentEntries.addView(empty, LinearLayout.LayoutParams(-1, -2))
        }

        currentScroll?.post { currentScroll.scrollTo(0, offset) }
    }

    private fun appendEvent(entry: LogEntry, time: String) {
        val color = when (entry.kind) {
            "success" -> UiKit.SUCCESS
            "error", "warning" -> UiKit.ERROR
            "info" -> UiKit.PRIMARY
            else -> UiKit.MUTED
        }

        val symbol = when (entry.kind) {
            "success" -> "✓"
            "error", "warning" -> "!"
            "change" -> "↻"
            else -> "i"
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(dp(12), dp(12), dp(18), dp(12))
            background = SettingsMotion.ripple(this@ActivityLogActivity)
            isClickable = true
            isFocusable = true
        }

        val icon = TextView(this).apply {
            text = symbol
            setTextColor(color)
            textSize = 21f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
        }
        val ip = LinearLayout.LayoutParams(dp(36), dp(32)).apply {
            leftMargin = dp(5)
            rightMargin = dp(17)
        }
        row.addView(icon, ip)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val headline = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = titleFor(entry.code)
            textSize = 15.5f
            setTextColor(UiKit.TEXT)
            setTypeface(null, Typeface.BOLD)
        }
        headline.addView(title, LinearLayout.LayoutParams(0, -2, 1f))

        val stamp = TextView(this).apply {
            text = time
            textSize = 12f
            setTextColor(UiKit.MUTED)
        }
        val tp = LinearLayout.LayoutParams(-2, -2).apply {
            leftMargin = dp(8)
        }
        headline.addView(stamp, tp)
        content.addView(headline)

        val sub = TextView(this).apply {
            text = subtitleFor(entry)
            textSize = 13f
            setTextColor(UiKit.MUTED)
            setPadding(0, dp(4), 0, 0)
        }
        content.addView(sub)

        if (entry.count > 1) {
            val repeated = TextView(this).apply {
                text = getString(R.string.activity_log_repeated, entry.count)
                textSize = 12f
                setTextColor(UiKit.MUTED)
                setPadding(0, dp(3), 0, 0)
            }
            content.addView(repeated)
        }

        val technical = TextView(this).apply {
            text = getString(
                R.string.activity_log_technical_item,
                entry.code, entry.kind, entry.detail, entry.count
            )
            textSize = 12f
            setTextColor(UiKit.MUTED)
            setTextIsSelectable(true)
            setPadding(0, dp(8), 0, 0)
            visibility = View.GONE
        }
        content.addView(technical)

        row.setOnClickListener {
            technical.visibility = if (technical.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        row.addView(content, LinearLayout.LayoutParams(0, -2, 1f))

        entries?.addView(row, LinearLayout.LayoutParams(-1, -2))
        val divider = SettingsListUi.separator(this)
        val d = LinearLayout.LayoutParams(-1, dp(1)).apply {
            leftMargin = dp(70)
        }
        entries?.addView(divider, d)
    }

    private fun subtitleFor(entry: LogEntry): String {
        if (entry.code.startsWith("app_added") ||
            entry.code.startsWith("app_enabled") ||
            entry.code.startsWith("app_disabled") ||
            entry.code.startsWith("app_removed")
        ) {
            return entry.detail
        }
        return when (entry.code) {
            "millet_repaired" -> getString(R.string.activity_log_desc_millet_repaired)
            "millet_error" -> getString(R.string.activity_log_desc_millet_error)
            "mipush_requested" -> getString(R.string.activity_log_desc_mipush_requested)
            "mipush_error" -> getString(R.string.activity_log_desc_mipush_error)
            "watch_registered" -> getString(R.string.activity_log_desc_watch_registered)
            "watch_verified" -> getString(R.string.activity_log_desc_watch_verified)
            "watch_error" -> getString(R.string.activity_log_desc_watch_error)
            "app_error" -> getString(R.string.activity_log_desc_app_error)
            else -> getString(R.string.activity_log_desc_other)
        }
    }

    private fun titleFor(code: String): String {
        return when (code) {
            "millet_repaired" -> getString(R.string.activity_log_title_millet_repaired)
            "millet_error" -> getString(R.string.activity_log_title_millet_error)
            "mipush_requested" -> getString(R.string.activity_log_title_mipush_requested)
            "mipush_error" -> getString(R.string.activity_log_title_mipush_error)
            "watch_registered" -> getString(R.string.activity_log_title_watch_registered)
            "watch_verified" -> getString(R.string.activity_log_title_watch_verified)
            "watch_error" -> getString(R.string.activity_log_title_watch_error)
            "app_added" -> getString(R.string.activity_log_title_app_added)
            "app_enabled" -> getString(R.string.activity_log_title_app_enabled)
            "app_disabled" -> getString(R.string.activity_log_title_app_disabled)
            "app_removed" -> getString(R.string.activity_log_title_app_removed)
            "app_error" -> getString(R.string.activity_log_title_app_error)
            else -> getString(R.string.activity_log_title_other)
        }
    }

    private fun copyTechnical() {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val summary = loadEntries().joinToString("\n") { entry ->
            getString(
                R.string.activity_log_technical_item,
                entry.code, entry.kind, entry.detail, entry.count
            )
        }
        clipboard.setPrimaryClip(
            ClipData.newPlainText(getString(R.string.gamewatch_logs), summary)
        )
        Toast.makeText(this, R.string.activity_log_copied, Toast.LENGTH_SHORT).show()
    }
}
