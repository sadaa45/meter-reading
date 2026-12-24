package com.meterswitch.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class MeterConfig(
    val id: String,
    val label: String,
    val accentColor: Int,
    val isSharedPair: Boolean = false
)

private data class MeterSnapshot(
    val config: MeterConfig,
    val base: Double,
    val current: Double,
    val target: Double,
    val consumed: Double,
    val avgPerDay: Double,
    val daysLeft: Int,
    val stopReading: Double,
    val isStopped: Boolean,
    val isDimmed: Boolean,
    val frozenReading: Double,
    val frozenConsumed: Double
)

private data class PaidBillRecord(
    val meterId: String,
    val meterLabel: String,
    val amountPkr: Double,
    val dateLabel: String
)

private data class ThemePalette(
    val isDark: Boolean,
    val bg: Int,
    val cardBg: Int,
    val inputBg: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val ringTrack: Int,
    val buttonFace: Int,
    val buttonShadow: Int,
    val buttonText: Int,
    val clearFace: Int,
    val clearShadow: Int,
    val resetFace: Int,
    val resetShadow: Int,
    val stopFace: Int,
    val primaryAccent: Int,
    val secondaryAccent: Int,
    val tertiaryAccent: Int
)

class MainActivity : Activity() {

    private val requestPickBackup = 4091

    private val sage = Color.parseColor("#A8B09A")
    private val olive = Color.parseColor("#747A5A")
    private val cream = Color.parseColor("#F2EDE2")
    private val sand = Color.parseColor("#D8C6A9")
    private val taupe = Color.parseColor("#A69682")
    private val darkBrown = Color.parseColor("#4E4035")

    private lateinit var meters: List<MeterConfig>
    private lateinit var rootScroll: ScrollView
    private lateinit var verticalStack: LinearLayout

    private var sharedPairContainer: LinearLayout? = null
    private var meter1Wrapper: FrameLayout? = null
    private var meter2Wrapper: FrameLayout? = null
    private var isSwitchingMeters = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val palette = currentPalette()
        meters = buildMeters(palette)

        rootScroll = ScrollView(this).apply {
            isFillViewport = true
            setPadding(dp(16), dp(22), dp(16), dp(28))
        }

        verticalStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        rootScroll.addView(verticalStack)
        setContentView(rootScroll)
        refreshUi()
        autoBackupToTxt(silent = true)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun buildMeters(palette: ThemePalette) = listOf(
        MeterConfig("219800", "Meter-1", palette.primaryAccent, isSharedPair = true),
        MeterConfig("221900", "Meter 2 Plot", palette.secondaryAccent, isSharedPair = true),
        MeterConfig("219700", "Meter 3 Jamshaid", palette.tertiaryAccent, isSharedPair = false)
    )

    private fun prefs() = getSharedPreferences("meterswitch_prefs", Context.MODE_PRIVATE)

    private fun activeSharedMeterId(): String =
        prefs().getString("active_shared_meter", "219800") ?: "219800"

    private fun formatExactStopDate(daysLeft: Int): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, daysLeft) }
        return SimpleDateFormat("EEE, MMM d, yyyy", Locale.US).format(cal.time)
    }

    private fun formatTodayDate(): String =
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date())

    private fun currentPalette(): ThemePalette {
        val isDark = prefs().getBoolean("dark_theme", true)
        return if (isDark) {
            ThemePalette(
                isDark = true,
                bg = Color.parseColor("#141210"),
                cardBg = Color.parseColor("#1F1B18"),
                inputBg = Color.parseColor("#2B2521"),
                border = Color.parseColor("#423932"),
                textPrimary = cream,
                textSecondary = sand,
                ringTrack = Color.parseColor("#352E28"),
                buttonFace = olive,
                buttonShadow = Color.parseColor("#3A3F2B"),
                buttonText = cream,
                clearFace = Color.parseColor("#6B5B4B"),
                clearShadow = Color.parseColor("#3A3027"),
                resetFace = darkBrown,
                resetShadow = Color.parseColor("#241C16"),
                stopFace = Color.parseColor("#8A4B38"),
                primaryAccent = sage,
                secondaryAccent = sand,
                tertiaryAccent = taupe
            )
        } else {
            ThemePalette(
                isDark = false,
                bg = cream,
                cardBg = Color.parseColor("#FAF7F2"),
                inputBg = Color.parseColor("#ECE4D8"),
                border = taupe,
                textPrimary = darkBrown,
                textSecondary = olive,
                ringTrack = Color.parseColor("#E2D8C8"),
                buttonFace = olive,
                buttonShadow = Color.parseColor("#4E533A"),
                buttonText = cream,
                clearFace = taupe,
                clearShadow = Color.parseColor("#6E6254"),
                resetFace = darkBrown,
                resetShadow = Color.parseColor("#2B221B"),
                stopFace = Color.parseColor("#9C4A33"),
                primaryAccent = olive,
                secondaryAccent = darkBrown,
                tertiaryAccent = taupe
            )
        }
    }

    private fun daysSinceLastEighth(): Int {
        val now = Calendar.getInstance()
        val lastEighth = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 8)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            if (after(now)) add(Calendar.MONTH, -1)
        }
        val diffMs = max(0L, now.timeInMillis - lastEighth.timeInMillis)
        return max(1, ceil(diffMs / 86_400_000.0).toInt())
    }

    private fun loadPaidBills(): MutableList<PaidBillRecord> {
        val raw = prefs().getString("paid_bills", "") ?: ""
        if (raw.isBlank()) return mutableListOf()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size >= 4) {
                val amt = parts[2].toDoubleOrNull() ?: return@mapNotNull null
                PaidBillRecord(parts[0], parts[1], amt, parts[3])
            } else null
        }.toMutableList()
    }

    private fun savePaidBills(list: List<PaidBillRecord>) {
        val encoded = list.joinToString("\n") { "${it.meterId}|${it.meterLabel}|${it.amountPkr}|${it.dateLabel}" }
        prefs().edit().putString("paid_bills", encoded).apply()
    }

    private fun backupFilePath(): File {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return if (downloads != null && (downloads.exists() || downloads.mkdirs())) {
            File(downloads, "MeterSwitch_backup.txt")
        } else {
            File(filesDir, "MeterSwitch_backup.txt")
        }
    }

    private fun serializeBackupText(): String {
        val p = prefs()
        val sb = StringBuilder()
        sb.appendLine("METERSWITCH_BACKUP_V1")
        sb.appendLine("dark_theme=${p.getBoolean("dark_theme", true)}")
        sb.appendLine("active_shared_meter=${activeSharedMeterId()}")
        for (m in meters) {
            sb.appendLine("meter=${m.id}")
            sb.appendLine("  base=${p.getFloat("base_${m.id}", 0f)}")
            sb.appendLine("  curr=${p.getFloat("curr_${m.id}", 0f)}")
            sb.appendLine("  target=${p.getFloat("target_${m.id}", 95f)}")
            sb.appendLine("  avg=${p.getFloat("avg_${m.id}", -1f)}")
            sb.appendLine("  stopped=${p.getBoolean("stopped_${m.id}", false)}")
            sb.appendLine("  frozen_days=${p.getInt("frozen_days_${m.id}", 30)}")
            sb.appendLine("  stop_reading=${p.getFloat("stop_reading_${m.id}", 0f)}")
            sb.appendLine("  stop_consumed=${p.getFloat("stop_consumed_${m.id}", 0f)}")
        }
        val bills = loadPaidBills()
        sb.appendLine("PAID_BILLS_START")
        for (b in bills) {
            sb.appendLine("bill|${b.meterId}|${b.meterLabel}|${b.amountPkr}|${b.dateLabel}")
        }
        sb.appendLine("PAID_BILLS_END")
        return sb.toString()
    }

    private fun autoBackupToTxt(silent: Boolean = true): File? {
        return try {
            val content = serializeBackupText()
            val primary = backupFilePath()
            primary.writeText(content)
            File(filesDir, "MeterSwitch_backup.txt").writeText(content)
            if (!silent) {
                Toast.makeText(this, "Saved ${primary.name}", Toast.LENGTH_SHORT).show()
            }
            primary
        } catch (_: Exception) {
            try {
                val fallback = File(filesDir, "MeterSwitch_backup.txt")
                fallback.writeText(serializeBackupText())
                fallback
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun restoreFromText(text: String): Boolean {
        if (!text.contains("METERSWITCH_BACKUP_V1")) return false
        val p = prefs()
        val editor = p.edit()
        var currentMeterId: String? = null
        val restoredBills = mutableListOf<PaidBillRecord>()

        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("dark_theme=") ->
                    editor.putBoolean("dark_theme", line.substringAfter("=").toBoolean())
                line.startsWith("active_shared_meter=") ->
                    editor.putString("active_shared_meter", line.substringAfter("="))
                line.startsWith("meter=") ->
                    currentMeterId = line.substringAfter("=")
                line.startsWith("bill|") -> {
                    val parts = line.split("|")
                    if (parts.size >= 5) {
                        val amt = parts[3].toDoubleOrNull()
                        if (amt != null) {
                            restoredBills.add(PaidBillRecord(parts[1], parts[2], amt, parts[4]))
                        }
                    }
                }
                currentMeterId != null && line.contains("=") -> {
                    val k = line.substringBefore("=").trim()
                    val v = line.substringAfter("=").trim()
                    val id = currentMeterId
                    when (k) {
                        "base" -> v.toFloatOrNull()?.let { editor.putFloat("base_$id", it) }
                        "curr" -> v.toFloatOrNull()?.let { editor.putFloat("curr_$id", it) }
                        "target" -> v.toFloatOrNull()?.let { editor.putFloat("target_$id", it) }
                        "avg" -> v.toFloatOrNull()?.let { editor.putFloat("avg_$id", it) }
                        "stopped" -> editor.putBoolean("stopped_$id", v.toBoolean())
                        "frozen_days" -> v.toIntOrNull()?.let { editor.putInt("frozen_days_$id", it) }
                        "stop_reading" -> v.toFloatOrNull()?.let { editor.putFloat("stop_reading_$id", it) }
                        "stop_consumed" -> v.toFloatOrNull()?.let { editor.putFloat("stop_consumed_$id", it) }
                    }
                }
            }
        }
        editor.apply()
        savePaidBills(restoredBills)
        autoBackupToTxt(silent = true)
        refreshUi()
        return true
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestPickBackup && resultCode == RESULT_OK) {
            val uri: Uri? = data?.data
            if (uri != null) {
                try {
                    val text = contentResolver.openInputStream(uri)?.use { input ->
                        BufferedReader(InputStreamReader(input)).readText()
                    } ?: ""
                    if (restoreFromText(text)) {
                        Toast.makeText(this, "Backup restored", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Invalid MeterSwitch backup file", Toast.LENGTH_SHORT).show()
                    }
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not read backup file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun snapshotFor(meter: MeterConfig, elapsedDays: Int): MeterSnapshot {
        val p = prefs()
        val base = p.getFloat("base_${meter.id}", 0f).toDouble()
        val current = p.getFloat("curr_${meter.id}", base.toFloat()).toDouble()
        val target = p.getFloat("target_${meter.id}", 95f).toDouble().coerceAtLeast(1.0)
        val savedAvg = p.getFloat("avg_${meter.id}", -1f).toDouble()

        val isStopped = p.getBoolean("stopped_${meter.id}", false)
        val isDimmed = meter.isSharedPair && meter.id != activeSharedMeterId()

        val consumed = max(0.0, current - base)
        val avgPerDay = when {
            savedAvg >= 0.0 -> savedAvg
            consumed > 0.0 -> consumed / elapsedDays
            else -> 0.0
        }
        val remaining = max(0.0, target - consumed)
        val computedDaysLeft = when {
            remaining <= 0.0 -> 0
            avgPerDay > 0.05 -> ceil(remaining / avgPerDay).toInt()
            else -> 30
        }

        val daysLeft = if (isStopped) {
            p.getInt("frozen_days_${meter.id}", computedDaysLeft)
        } else {
            computedDaysLeft
        }

        val frozenReading = p.getFloat("stop_reading_${meter.id}", current.toFloat()).toDouble()
        val frozenConsumed = p.getFloat("stop_consumed_${meter.id}", consumed.toFloat()).toDouble()

        return MeterSnapshot(
            config = meter,
            base = base,
            current = current,
            target = target,
            consumed = consumed,
            avgPerDay = avgPerDay,
            daysLeft = daysLeft,
            stopReading = base + target,
            isStopped = isStopped,
            isDimmed = isDimmed,
            frozenReading = frozenReading,
            frozenConsumed = frozenConsumed
        )
    }

    private fun setMeterStopped(meterId: String, stop: Boolean, elapsedDays: Int) {
        val p = prefs()
        val meter = meters.first { it.id == meterId }
        val snap = snapshotFor(meter, elapsedDays)
        val editor = p.edit()
        if (stop) {
            editor
                .putBoolean("stopped_$meterId", true)
                .putInt("frozen_days_$meterId", snap.daysLeft)
                .putFloat("stop_reading_$meterId", snap.current.toFloat())
                .putFloat("stop_consumed_$meterId", snap.consumed.toFloat())
        } else {
            editor.putBoolean("stopped_$meterId", false)
        }
        editor.apply()
        autoBackupToTxt(silent = true)
    }

    private fun switchSharedMetersWithAnimation() {
        if (isSwitchingMeters) return
        isSwitchingMeters = true

        val elapsedDays = daysSinceLastEighth()
        val currentActive = activeSharedMeterId()
        val nextActive = if (currentActive == "219800") "221900" else "219800"

        val outgoingView = if (currentActive == "219800") meter1Wrapper else meter2Wrapper
        val incomingView = if (nextActive == "219800") meter1Wrapper else meter2Wrapper

        val applySwitchState = {
            setMeterStopped(currentActive, true, elapsedDays)
            setMeterStopped(nextActive, false, elapsedDays)
            prefs().edit().putString("active_shared_meter", nextActive).apply()
            autoBackupToTxt(silent = true)
            refreshUi()
        }

        if (outgoingView == null || incomingView == null) {
            applySwitchState()
            isSwitchingMeters = false
            return
        }

        val tuckOffsetY = dp(28).toFloat()
        val tuckOffsetX = dp(18).toFloat()
        val interpolator = AccelerateDecelerateInterpolator()

        incomingView.translationZ = dp(18).toFloat()
        outgoingView.translationZ = dp(1).toFloat()

        val outAnim = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(outgoingView, View.TRANSLATION_Y, 0f, tuckOffsetY),
                ObjectAnimator.ofFloat(outgoingView, View.TRANSLATION_X, 0f, -tuckOffsetX),
                ObjectAnimator.ofFloat(outgoingView, View.SCALE_X, 1f, 0.93f),
                ObjectAnimator.ofFloat(outgoingView, View.SCALE_Y, 1f, 0.93f),
                ObjectAnimator.ofFloat(outgoingView, View.ALPHA, 1f, 0.35f)
            )
            duration = 250L
            this.interpolator = interpolator
        }

        val inAnim = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(incomingView, View.TRANSLATION_Y, -tuckOffsetY, 0f),
                ObjectAnimator.ofFloat(incomingView, View.TRANSLATION_X, tuckOffsetX, 0f),
                ObjectAnimator.ofFloat(incomingView, View.SCALE_X, 0.96f, 1f),
                ObjectAnimator.ofFloat(incomingView, View.SCALE_Y, 0.96f, 1f),
                ObjectAnimator.ofFloat(incomingView, View.ALPHA, 0.65f, 1f)
            )
            duration = 260L
            this.interpolator = interpolator
        }

        outAnim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                applySwitchState()

                val freshActive = if (nextActive == "219800") meter1Wrapper else meter2Wrapper
                val freshTucked = if (currentActive == "219800") meter1Wrapper else meter2Wrapper

                freshTucked?.apply {
                    translationZ = dp(1).toFloat()
                    translationY = dp(10).toFloat()
                    scaleX = 0.96f
                    scaleY = 0.96f
                    animate()
                        .translationY(0f)
                        .scaleX(0.98f)
                        .scaleY(0.98f)
                        .setDuration(200L)
                        .setInterpolator(interpolator)
                        .start()
                }

                freshActive?.apply {
                    translationZ = dp(20).toFloat()
                    translationY = -dp(12).toFloat()
                    animate()
                        .translationY(0f)
                        .setDuration(220L)
                        .setInterpolator(interpolator)
                        .withEndAction { isSwitchingMeters = false }
                        .start()
                } ?: run { isSwitchingMeters = false }
            }
        })

        outAnim.start()
        inAnim.start()
    }

    private fun roundedBg(fillColor: Int, strokeColor: Int? = null, radiusDp: Int = 18): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }
    }

    private fun poppedButtonBg(
        faceColor: Int,
        shadowColor: Int,
        radiusDp: Int = 16,
        depthDp: Int = 4
    ): StateListDrawable {
        val r = dp(radiusDp).toFloat()
        val d = dp(depthDp)

        val shadow = GradientDrawable().apply {
            setColor(shadowColor)
            cornerRadius = r
        }
        val face = GradientDrawable().apply {
            setColor(faceColor)
            cornerRadius = r
        }
        val normal = LayerDrawable(arrayOf(shadow, face)).apply {
            setLayerInset(1, 0, 0, 0, d)
        }

        val pressedFace = GradientDrawable().apply {
            setColor(shadowColor)
            cornerRadius = r
        }
        val pressed = LayerDrawable(arrayOf(pressedFace)).apply {
            setLayerInset(0, 0, d, 0, 0)
        }

        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    private fun openMenuDialog() {
        val p = prefs()
        val palette = currentPalette()
        val bills = loadPaidBills()

        val scroll = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            setPadding(dp(18), dp(18), dp(18), dp(16))
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        box.addView(TextView(this).apply {
            text = "MeterSwitch Menu"
            textSize = 21f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
        })
        box.addView(TextView(this).apply {
            text = "Backup: ${backupFilePath().absolutePath}"
            textSize = 11f
            setTextColor(palette.textSecondary)
            setPadding(0, dp(3), 0, dp(14))
        })

        val backupRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        val backupBtn = Button(this).apply {
            text = "Save TXT Now"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            background = poppedButtonBg(palette.buttonFace, palette.buttonShadow, 14, 4)
            setTextColor(palette.buttonText)
            elevation = dp(4).toFloat()
            stateListAnimator = null
            setPadding(dp(10), dp(10), dp(10), dp(14))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(5)
            }
            setOnClickListener { autoBackupToTxt(silent = false) }
        }
        val restoreBtn = Button(this).apply {
            text = "Restore TXT"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            background = poppedButtonBg(palette.clearFace, palette.clearShadow, 14, 4)
            setTextColor(cream)
            elevation = dp(4).toFloat()
            stateListAnimator = null
            setPadding(dp(10), dp(10), dp(10), dp(14))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(5)
            }
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/*"
                }
                startActivityForResult(intent, requestPickBackup)
            }
        }
        backupRow.addView(backupBtn)
        backupRow.addView(restoreBtn)
        box.addView(backupRow)

        val payCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.cardBg, palette.border, 18)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        payCard.addView(TextView(this).apply {
            text = "Mark Bill as Paid"
            textSize = 15f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(8))
        })

        val meterLabels = meters.map { "${it.label} (${it.id})" }
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                meterLabels
            )
            background = roundedBg(palette.inputBg, palette.border, 12)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        payCard.addView(spinner)

        val amountInput = EditText(this).apply {
            hint = "Bill amount (PKR)"
            setHintTextColor(palette.textSecondary)
            setTextColor(palette.textPrimary)
            background = roundedBg(palette.inputBg, palette.border, 14)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        payCard.addView(amountInput)

        val historyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        fun renderBills() {
            historyBox.removeAllViews()
            val currentBills = loadPaidBills()
            if (currentBills.isEmpty()) {
                historyBox.addView(TextView(this).apply {
                    text = "No paid bills recorded yet."
                    textSize = 12f
                    setTextColor(palette.textSecondary)
                })
                return
            }
            for (rec in currentBills.asReversed()) {
                historyBox.addView(TextView(this).apply {
                    text = "Paid · ${rec.meterLabel} (${rec.meterId}) — PKR ${rec.amountPkr.roundToInt()} · ${rec.dateLabel}"
                    textSize = 12f
                    setTextColor(palette.textPrimary)
                    setPadding(0, dp(4), 0, dp(4))
                })
            }
        }

        val markPaidBtn = Button(this).apply {
            text = "PAID"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = poppedButtonBg(palette.buttonFace, palette.buttonShadow, 14, 4)
            setTextColor(palette.buttonText)
            elevation = dp(4).toFloat()
            stateListAnimator = null
            setPadding(dp(14), dp(10), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            setOnClickListener {
                val amount = amountInput.text.toString().toDoubleOrNull()
                if (amount == null || amount <= 0.0) {
                    Toast.makeText(this@MainActivity, "Enter bill amount", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val chosen = meters[spinner.selectedItemPosition]
                val updated = loadPaidBills().apply {
                    add(PaidBillRecord(chosen.id, chosen.label, amount, formatTodayDate()))
                }
                savePaidBills(updated)
                autoBackupToTxt(silent = true)
                amountInput.setText("")
                renderBills()
                Toast.makeText(this@MainActivity, "Recorded ${chosen.label} paid", Toast.LENGTH_SHORT).show()
            }
        }
        payCard.addView(markPaidBtn)
        payCard.addView(historyBox)
        renderBills()
        box.addView(payCard)

        val dialog = AlertDialog.Builder(this).setView(scroll).create()
        val doneBtn = Button(this).apply {
            text = "Done"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = poppedButtonBg(palette.resetFace, palette.resetShadow, 14, 4)
            setTextColor(cream)
            elevation = dp(4).toFloat()
            stateListAnimator = null
            setPadding(dp(14), dp(10), dp(14), dp(14))
            setOnClickListener { dialog.dismiss() }
        }
        box.addView(doneBtn)
        scroll.addView(box)

        dialog.window?.setBackgroundDrawable(roundedBg(palette.bg, palette.border, 24))
        dialog.show()
    }

    private fun buildMeterCard(snap: MeterSnapshot, palette: ThemePalette, ringSize: Int): FrameLayout {
        val meter = snap.config
        val wrapper = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
            translationZ = if (snap.isDimmed) dp(1).toFloat() else dp(12).toFloat()
        }

        val rowCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = poppedButtonBg(palette.cardBg, palette.border, 24, 5)
            elevation = dp(4).toFloat()
            stateListAnimator = null
            setPadding(dp(12), dp(14), dp(14), dp(18))
            setOnClickListener { openReadingDialog(meter) }
        }

        val ringView = MeterRingView(
            context = this,
            meter = meter,
            palette = palette,
            consumed = snap.consumed,
            targetUnits = snap.target,
            daysLeft = snap.daysLeft,
            isStopped = snap.isStopped,
            density = resources.displayMetrics.density
        ).apply {
            layoutParams = LinearLayout.LayoutParams(ringSize, ringSize)
            setOnClickListener { openReadingDialog(meter) }
        }

        val infoColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(12)
            }
        }

        infoColumn.addView(TextView(this).apply {
            text = meter.label
            textSize = 19f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
        })

        infoColumn.addView(TextView(this).apply {
            text = meter.id
            textSize = 14f
            setTextColor(meter.accentColor)
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(2), 0, dp(4))
        })

        if (snap.isStopped) {
            infoColumn.addView(TextView(this).apply {
                text = "Stopped @ ${snap.frozenReading.toInt()} · ${snap.frozenConsumed.toInt()}u"
                textSize = 11f
                setTextColor(palette.textSecondary)
            })
        }

        rowCard.addView(ringView)
        rowCard.addView(infoColumn)
        wrapper.addView(rowCard)

        if (snap.isDimmed) {
            val blackoutOverlay = View(this).apply {
                background = roundedBg(Color.argb(155, 10, 9, 8), null, 24)
                isClickable = true
                setOnClickListener { openReadingDialog(meter) }
            }
            val tag = TextView(this).apply {
                text = "OFF · TAP TO VIEW"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(cream)
                background = roundedBg(Color.argb(215, 78, 64, 53), null, 10)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = dp(10)
                    rightMargin = dp(12)
                }
            }
            wrapper.addView(blackoutOverlay, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            wrapper.addView(tag)
        }

        return wrapper
    }

    private fun refreshUi() {
        val p = prefs()
        val palette = currentPalette()
        meters = buildMeters(palette)

        val elapsedDays = daysSinceLastEighth()
        val snapshots = meters.map { snapshotFor(it, elapsedDays) }
        val activeId = activeSharedMeterId()
        val screenW = resources.displayMetrics.widthPixels
        val ringSize = (screenW * 0.41f).toInt().coerceIn(dp(130), dp(200))

        rootScroll.setBackgroundColor(palette.bg)
        verticalStack.removeAllViews()

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(16)
            }
        }

        val menuButton = Button(this).apply {
            text = "Menu"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = poppedButtonBg(palette.clearFace, palette.clearShadow, 14, 4)
            setTextColor(cream)
            elevation = dp(4).toFloat()
            stateListAnimator = null
            setPadding(dp(16), dp(10), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(10) }
            setOnClickListener { openMenuDialog() }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "MeterSwitch"
            textSize = 24f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(this).apply {
            text = "Active: $activeId · 8th cycle"
            textSize = 12f
            setTextColor(palette.textSecondary)
        })

        val themeButton = Button(this).apply {
            text = if (palette.isDark) "Light" else "Dark"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = poppedButtonBg(palette.buttonFace, palette.buttonShadow, 14, 4)
            setTextColor(palette.buttonText)
            elevation = dp(4).toFloat()
            stateListAnimator = null
            setPadding(dp(18), dp(10), dp(18), dp(14))
            setOnClickListener {
                p.edit().putBoolean("dark_theme", !palette.isDark).apply()
                autoBackupToTxt(silent = true)
                refreshUi()
            }
        }

        headerRow.addView(menuButton)
        headerRow.addView(titleCol)
        headerRow.addView(themeButton)
        verticalStack.addView(headerRow)

        val chartCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.cardBg, palette.border, 22)
            elevation = dp(3).toFloat()
            setPadding(dp(14), dp(14), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(16)
            }
        }
        chartCard.addView(TextView(this).apply {
            text = "Meter Comparison"
            textSize = 14f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), 0, 0, dp(8))
        })
        chartCard.addView(MeterComparisonChartView(this, snapshots, palette, resources.displayMetrics.density).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(152)
            )
        })
        verticalStack.addView(chartCard)

        val switchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        val switchBtn = Button(this).apply {
            text = "SWITCH"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            background = poppedButtonBg(palette.buttonFace, palette.buttonShadow, 14, 4)
            setTextColor(palette.buttonText)
            elevation = dp(4).toFloat()
            stateListAnimator = null
            setPadding(dp(18), dp(8), dp(18), dp(12))
            setOnClickListener { switchSharedMetersWithAnimation() }
        }
        switchRow.addView(switchBtn)
        verticalStack.addView(switchRow)

        val m1Card = buildMeterCard(snapshots[0], palette, ringSize)
        val m2Card = buildMeterCard(snapshots[1], palette, ringSize)
        meter1Wrapper = m1Card
        meter2Wrapper = m2Card

        val pairContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        if (activeId == "221900") {
            pairContainer.addView(m2Card)
            pairContainer.addView(m1Card)
        } else {
            pairContainer.addView(m1Card)
            pairContainer.addView(m2Card)
        }
        sharedPairContainer = pairContainer
        verticalStack.addView(pairContainer)

        verticalStack.addView(buildMeterCard(snapshots[2], palette, ringSize))
    }

    private fun openReadingDialog(meter: MeterConfig) {
        val p = prefs()
        val palette = currentPalette()
        val elapsedDays = daysSinceLastEighth()
        var snap = snapshotFor(meter, elapsedDays)
        var updatingInputs = false

        val dialogScroll = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            setPadding(dp(18), dp(18), dp(18), dp(14))
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        val titleGroup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleGroup.addView(TextView(this).apply {
            text = meter.label
            textSize = 21f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
        })
        titleGroup.addView(TextView(this).apply {
            text = meter.id
            textSize = 13f
            setTextColor(meter.accentColor)
            typeface = Typeface.MONOSPACE
        })

        val autoBadge = TextView(this).apply {
            text = if (snap.isStopped) "STOPPED" else "AUTO-SAVED"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(cream)
            background = roundedBg(if (snap.isStopped) palette.stopFace else palette.buttonFace, null, 10)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        topHeader.addView(titleGroup)
        topHeader.addView(autoBadge)
        box.addView(topHeader)

        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.cardBg, meter.accentColor, 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }

        val consumedVal = TextView(this).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD }
        val avgVal = TextView(this).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.textPrimary) }
        val stopVal = TextView(this).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.textPrimary) }
        val stopDateVal = TextView(this).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(meter.accentColor) }
        val statusVal = TextView(this).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.textSecondary) }

        fun addStatRow(label: String, valueView: TextView) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(3), 0, dp(3))
            }
            line.addView(TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(palette.textSecondary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            line.addView(valueView)
            statsCard.addView(line)
        }

        addStatRow("Consumed", consumedVal)
        addStatRow("Daily average", avgVal)
        addStatRow("Stop reading", stopVal)
        addStatRow("Stop on date", stopDateVal)
        addStatRow("Meter status", statusVal)
        box.addView(statsCard)

        fun updateStatsCard() {
            snap = snapshotFor(meter, elapsedDays)
            consumedVal.text = "${snap.consumed.toInt()} / ${snap.target.toInt()} u"
            consumedVal.setTextColor(meter.accentColor)
            avgVal.text = "${String.format(Locale.US, "%.2f", snap.avgPerDay)} u/day"
            stopVal.text = "${snap.stopReading.toInt()}"
            stopDateVal.text = if (snap.avgPerDay > 0.05) {
                "${formatExactStopDate(snap.daysLeft)} (${snap.daysLeft}d)"
            } else {
                "Set baseline & avg"
            }
            statusVal.text = if (snap.isStopped) {
                "Stopped @ ${snap.frozenReading.toInt()} (${snap.frozenConsumed.toInt()}u)"
            } else {
                "Running"
            }
            autoBadge.text = if (snap.isStopped) "STOPPED" else "AUTO-SAVED"
            autoBadge.background = roundedBg(if (snap.isStopped) palette.stopFace else palette.buttonFace, null, 10)
        }

        fun styledInput(caption: String, hintText: String, initialValue: String): EditText {
            box.addView(TextView(this).apply {
                text = caption
                textSize = 12f
                setTextColor(palette.textSecondary)
                setPadding(dp(2), dp(8), 0, dp(4))
            })
            return EditText(this).apply {
                hint = hintText
                setHintTextColor(palette.textSecondary)
                setTextColor(palette.textPrimary)
                background = roundedBg(palette.inputBg, palette.border, 14)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(initialValue)
            }.also { box.addView(it) }
        }

        val baseInput = styledInput(
            "1. Baseline reading (where cycle starts)",
            "e.g. 14200",
            if (snap.base > 0.0) snap.base.toInt().toString() else ""
        )
        val targetInput = styledInput(
            "2. Units to use",
            "Default 95",
            snap.target.toInt().toString()
        )
        val avgInput = styledInput(
            "3. Average units consumed per day",
            "Auto-uses cycle avg if blank",
            if (p.getFloat("avg_${meter.id}", -1f) >= 0f)
                String.format(Locale.US, "%.1f", p.getFloat("avg_${meter.id}", 0f))
            else ""
        )

        val autoSaveWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (updatingInputs) return
                val baseVal = baseInput.text.toString().toFloatOrNull() ?: 0f
                val targetVal = (targetInput.text.toString().toFloatOrNull() ?: 95f).coerceAtLeast(1f)
                val avgText = avgInput.text.toString().trim()
                val avgVal = avgText.toFloatOrNull()

                val editor = p.edit()
                    .putFloat("base_${meter.id}", baseVal)
                    .putFloat("target_${meter.id}", targetVal)

                if (avgVal != null && avgVal >= 0f) {
                    editor.putFloat("avg_${meter.id}", avgVal)
                    val estCurr = baseVal + (avgVal * elapsedDays)
                    editor.putFloat("curr_${meter.id}", estCurr)
                } else if (avgText.isEmpty()) {
                    editor.remove("avg_${meter.id}")
                }
                editor.apply()
                autoBackupToTxt(silent = true)

                updateStatsCard()
                refreshUi()
            }
        }

        baseInput.addTextChangedListener(autoSaveWatcher)
        targetInput.addTextChangedListener(autoSaveWatcher)
        avgInput.addTextChangedListener(autoSaveWatcher)

        updateStatsCard()

        val dialog = AlertDialog.Builder(this)
            .setView(dialogScroll)
            .create()

        fun makeActionBtn(
            label: String,
            face: Int,
            shadow: Int,
            textCol: Int,
            onClick: () -> Unit
        ): Button {
            return Button(this).apply {
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                background = poppedButtonBg(face, shadow, 14, 4)
                setTextColor(textCol)
                elevation = dp(4).toFloat()
                stateListAnimator = null
                setPadding(dp(8), dp(10), dp(8), dp(14))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                }
                setOnClickListener { onClick() }
            }
        }

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(18) }
        }

        actionsRow.addView(makeActionBtn("Clear", palette.clearFace, palette.clearShadow, cream) {
            p.edit()
                .remove("curr_${meter.id}")
                .remove("avg_${meter.id}")
                .apply()
            autoBackupToTxt(silent = true)
            updatingInputs = true
            avgInput.setText("")
            updatingInputs = false
            updateStatsCard()
            refreshUi()
        })

        actionsRow.addView(makeActionBtn("Reset", palette.resetFace, palette.resetShadow, cream) {
            p.edit()
                .remove("base_${meter.id}")
                .remove("curr_${meter.id}")
                .remove("avg_${meter.id}")
                .remove("stopped_${meter.id}")
                .remove("frozen_days_${meter.id}")
                .remove("stop_reading_${meter.id}")
                .remove("stop_consumed_${meter.id}")
                .putFloat("target_${meter.id}", 95f)
                .apply()
            autoBackupToTxt(silent = true)
            updatingInputs = true
            baseInput.setText("")
            targetInput.setText("95")
            avgInput.setText("")
            updatingInputs = false
            updateStatsCard()
            refreshUi()
        })

        actionsRow.addView(makeActionBtn("Done", palette.buttonFace, palette.buttonShadow, palette.buttonText) {
            dialog.dismiss()
        })

        box.addView(actionsRow)
        dialogScroll.addView(box)

        dialog.window?.setBackgroundDrawable(roundedBg(palette.bg, palette.border, 24))
        dialog.show()
    }
}

private class MeterComparisonChartView(
    context: Context,
    private val snapshots: List<MeterSnapshot>,
    private val palette: ThemePalette,
    private val density: Float
) : View(context) {

    private fun dp(v: Float): Float = v * density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.ringTrack
    }
    private val limitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        strokeWidth = dp(1.5f)
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(dp(6f), dp(5f)), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        textSize = dp(11f)
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textPrimary
        textSize = dp(12f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (snapshots.isEmpty()) return

        val topPad = dp(22f)
        val bottomPad = dp(26f)
        val chartHeight = max(dp(24f), height - topPad - bottomPad)
        val maxScale = max(100.0, snapshots.maxOf { max(it.target, it.consumed) })

        val refTarget = snapshots.first().target
        val refY = topPad + chartHeight * (1f - (refTarget / maxScale).toFloat())
        canvas.drawLine(dp(6f), refY, width - dp(6f), refY, limitPaint)

        val slotWidth = width.toFloat() / snapshots.size
        val barWidth = min(dp(58f), slotWidth * 0.56f)
        val corner = dp(11f)

        snapshots.forEachIndexed { i, snap ->
            val cx = slotWidth * i + slotWidth / 2f
            val left = cx - barWidth / 2f
            val right = cx + barWidth / 2f

            canvas.drawRoundRect(RectF(left, topPad, right, topPad + chartHeight), corner, corner, trackPaint)

            val ratio = (snap.consumed / maxScale).coerceIn(0.0, 1.0).toFloat()
            val barTop = topPad + chartHeight * (1f - ratio)
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = snap.config.accentColor }
            canvas.drawRoundRect(RectF(left, barTop, right, topPad + chartHeight), corner, corner, barPaint)

            canvas.drawText("${snap.consumed.toInt()}u", cx, max(dp(14f), barTop - dp(5f)), valuePaint)
            canvas.drawText(snap.config.label.substringBefore(" "), cx, height - dp(6f), labelPaint)
        }
    }
}

private class MeterRingView(
    context: Context,
    private val meter: MeterConfig,
    private val palette: ThemePalette,
    private val consumed: Double,
    private val targetUnits: Double,
    private val daysLeft: Int,
    private val isStopped: Boolean,
    private val density: Float
) : View(context) {

    private fun dp(v: Float): Float = v * density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(11f)
        color = palette.ringTrack
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(11f)
        strokeCap = Paint.Cap.ROUND
        color = meter.accentColor
    }
    private val idPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textPrimary
        textSize = dp(15f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val daysPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (isStopped) palette.textSecondary else meter.accentColor
        textSize = dp(14f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val unitsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        textSize = dp(12f)
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = dp(13f)
        val size = min(width, height) - pad * 2
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        val rect = RectF(left, top, left + size, top + size)

        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        val ratio = if (targetUnits > 0.0) min(consumed / targetUnits, 1.0) else 0.0
        canvas.drawArc(rect, -90f, (ratio * 360.0).toFloat(), false, arcPaint)

        val cx = width / 2f
        val cy = height / 2f
        canvas.drawText(meter.id, cx, cy - dp(14f), idPaint)
        canvas.drawText(if (isStopped) "${daysLeft}d STOP" else "${daysLeft}d left", cx, cy + dp(4f), daysPaint)
        canvas.drawText("${consumed.toInt()} u", cx, cy + dp(22f), unitsPaint)
    }
}
