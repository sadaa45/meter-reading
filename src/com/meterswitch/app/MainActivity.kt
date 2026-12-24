package com.meterswitch.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class MeterConfig(
    val id: String,
    val label: String,
    val accentColor: Int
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
    val buttonBg: Int,
    val buttonText: Int
)

class MainActivity : Activity() {

    private val meters = listOf(
        MeterConfig("219800", "Meter-1", Color.parseColor("#22C55E")),
        MeterConfig("221900", "Meter 2 Plot", Color.parseColor("#0284C7")),
        MeterConfig("219700", "Meter 3 Jamshaid", Color.parseColor("#D97706"))
    )

    private lateinit var rootScroll: ScrollView
    private lateinit var verticalStack: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        rootScroll = ScrollView(this).apply {
            setPadding(36, 48, 36, 56)
        }

        verticalStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        rootScroll.addView(verticalStack)
        setContentView(rootScroll)
        refreshUi()
    }

    private fun prefs() = getSharedPreferences("meterswitch_prefs", Context.MODE_PRIVATE)

    private fun currentEpochDay(): Long = System.currentTimeMillis() / 86_400_000L

    private fun formatEpochDay(epochDay: Long): String {
        val ms = epochDay * 86_400_000L
        return SimpleDateFormat("EEE, MMM d", Locale.US).format(Date(ms))
    }

    private fun currentPalette(): ThemePalette {
        val isDark = prefs().getBoolean("dark_theme", true)
        return if (isDark) {
            ThemePalette(
                isDark = true,
                bg = Color.parseColor("#0B1120"),
                cardBg = Color.parseColor("#111827"),
                inputBg = Color.parseColor("#1E293B"),
                border = Color.parseColor("#334155"),
                textPrimary = Color.WHITE,
                textSecondary = Color.parseColor("#94A3B8"),
                ringTrack = Color.parseColor("#1E293B"),
                buttonBg = Color.parseColor("#1E293B"),
                buttonText = Color.WHITE
            )
        } else {
            ThemePalette(
                isDark = false,
                bg = Color.parseColor("#F1F5F9"),
                cardBg = Color.WHITE,
                inputBg = Color.parseColor("#F8FAFC"),
                border = Color.parseColor("#CBD5E1"),
                textPrimary = Color.parseColor("#0F172A"),
                textSecondary = Color.parseColor("#475569"),
                ringTrack = Color.parseColor("#CBD5E1"),
                buttonBg = Color.parseColor("#E2E8F0"),
                buttonText = Color.parseColor("#0F172A")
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

    private fun formatSwitchDate(daysLeft: Int): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, daysLeft) }
        return SimpleDateFormat("EEE, MMM d", Locale.US).format(cal.time)
    }

    private fun roundedBg(fillColor: Int, strokeColor: Int? = null, radius: Float = 28f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            cornerRadius = radius
            if (strokeColor != null) setStroke(2, strokeColor)
        }
    }

    private fun computeAvgPerDay(meterId: String, consumed: Double, elapsedDays: Int): Double {
        val p = prefs()
        val loggedAvg = p.getFloat("avg_${meterId}", 0f).toDouble()
        val cycleAvg = if (consumed > 0.0) consumed / elapsedDays else 0.0
        return when {
            loggedAvg > 0.0 && cycleAvg > 0.0 -> (loggedAvg * 0.65) + (cycleAvg * 0.35)
            loggedAvg > 0.0 -> loggedAvg
            else -> cycleAvg
        }
    }

    private fun refreshUi() {
        val p = prefs()
        val palette = currentPalette()
        val elapsedDays = daysSinceLastEighth()

        rootScroll.setBackgroundColor(palette.bg)
        verticalStack.removeAllViews()

        val themeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 28)
            }
        }

        val themeButton = Button(this).apply {
            text = if (palette.isDark) "Light Theme" else "Dark Theme"
            textSize = 14f
            background = roundedBg(palette.buttonBg, palette.border, 24f)
            setTextColor(palette.buttonText)
            setPadding(32, 16, 32, 16)
            setOnClickListener {
                p.edit().putBoolean("dark_theme", !palette.isDark).apply()
                refreshUi()
            }
        }
        themeRow.addView(themeButton)
        verticalStack.addView(themeRow)

        for (meter in meters) {
            val base = p.getFloat("base_${meter.id}", 0f).toDouble()
            val current = p.getFloat("curr_${meter.id}", 0f).toDouble()
            val targetUnits = p.getFloat("target_${meter.id}", 95f).toDouble().coerceAtLeast(1.0)

            val consumed = max(0.0, current - base)
            val avgPerDay = computeAvgPerDay(meter.id, consumed, elapsedDays)
            val remainingUnits = max(0.0, targetUnits - consumed)
            val daysLeft = when {
                remainingUnits <= 0.0 -> 0
                avgPerDay > 0.05 -> ceil(remainingUnits / avgPerDay).toInt()
                else -> 30
            }

            val rowCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBg(palette.cardBg, palette.border, 36f)
                setPadding(24, 24, 28, 24)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, 32)
                }
                setOnClickListener { openReadingDialog(meter) }
            }

            val ringView = MeterRingView(
                context = this,
                meter = meter,
                palette = palette,
                consumed = consumed,
                targetUnits = targetUnits,
                daysLeft = daysLeft
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, 540, 0.58f)
                setOnClickListener { openReadingDialog(meter) }
            }

            val labelColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.42f).apply {
                    setMargins(24, 0, 0, 0)
                }
            }

            val titleView = TextView(this).apply {
                text = meter.label
                textSize = 22f
                setTextColor(palette.textPrimary)
                typeface = Typeface.DEFAULT_BOLD
            }

            val idView = TextView(this).apply {
                text = meter.id
                textSize = 16f
                setTextColor(meter.accentColor)
                typeface = Typeface.MONOSPACE
                setPadding(0, 8, 0, 0)
            }

            labelColumn.addView(titleView)
            labelColumn.addView(idView)

            rowCard.addView(ringView)
            rowCard.addView(labelColumn)
            verticalStack.addView(rowCard)
        }
    }

    private fun openReadingDialog(meter: MeterConfig) {
        val p = prefs()
        val palette = currentPalette()
        val elapsedDays = daysSinceLastEighth()
        val todayDay = currentEpochDay()

        val base = p.getFloat("base_${meter.id}", 0f).toDouble()
        val current = p.getFloat("curr_${meter.id}", 0f).toDouble()
        val targetUnits = p.getFloat("target_${meter.id}", 95f).toDouble().coerceAtLeast(1.0)
        val lastReading = p.getFloat("last_reading_${meter.id}", current.toFloat()).toDouble()
        val lastReadingDay = p.getLong("last_reading_day_${meter.id}", -1L)

        val consumed = max(0.0, current - base)
        val stopReading = base + targetUnits
        val avgPerDay = computeAvgPerDay(meter.id, consumed, elapsedDays)
        val remainingUnits = max(0.0, targetUnits - consumed)
        val daysLeft = when {
            remainingUnits <= 0.0 -> 0
            avgPerDay > 0.05 -> ceil(remainingUnits / avgPerDay).toInt()
            else -> 30
        }
        val switchDate = if (avgPerDay > 0.05) formatSwitchDate(daysLeft) else "Add reading"
        val lastLoggedLabel = if (lastReadingDay >= 0L) formatEpochDay(lastReadingDay) else "Not logged yet"

        val dialogScroll = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            setPadding(36, 28, 36, 16)
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val heading = TextView(this).apply {
            text = meter.label
            textSize = 22f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
        }
        val subHeading = TextView(this).apply {
            text = "Meter ID · ${meter.id}"
            textSize = 14f
            setTextColor(meter.accentColor)
            typeface = Typeface.MONOSPACE
            setPadding(0, 4, 0, 20)
        }
        box.addView(heading)
        box.addView(subHeading)

        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.cardBg, meter.accentColor, 24f)
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 24)
            }
        }

        fun statRow(label: String, value: String, valueColor: Int = palette.textPrimary) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 6, 0, 6)
            }
            val k = TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(palette.textSecondary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val v = TextView(this).apply {
                text = value
                textSize = 14f
                setTextColor(valueColor)
                typeface = Typeface.DEFAULT_BOLD
            }
            line.addView(k)
            line.addView(v)
            statsCard.addView(line)
        }

        statRow("Consumed", "${consumed.toInt()} / ${targetUnits.toInt()} u", meter.accentColor)
        statRow("Daily average", "${String.format(Locale.US, "%.2f", avgPerDay)} u/day")
        statRow("Stop reading", "${stopReading.toInt()}")
        statRow("Change by", "$switchDate ($daysLeft d)")
        statRow("Last reading date", lastLoggedLabel)
        box.addView(statsCard)

        fun styledInput(caption: String, hintText: String, initialValue: String): EditText {
            val cap = TextView(this).apply {
                text = caption
                textSize = 13f
                setTextColor(palette.textSecondary)
                setPadding(4, 12, 0, 6)
            }
            box.addView(cap)
            return EditText(this).apply {
                hint = hintText
                setHintTextColor(palette.textSecondary)
                setTextColor(palette.textPrimary)
                background = roundedBg(palette.inputBg, palette.border, 18f)
                setPadding(24, 18, 24, 18)
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(initialValue)
            }.also { box.addView(it) }
        }

        val baseInput = styledInput(
            "1. Baseline (last month reading)",
            "e.g. 14200",
            if (base > 0.0) base.toInt().toString() else ""
        )
        val targetInput = styledInput(
            "2. Target units to use",
            "Default 95",
            targetUnits.toInt().toString()
        )
        val currInput = styledInput(
            "3. Current meter reading",
            "Enter latest reading",
            if (current > 0.0) current.toInt().toString() else ""
        )
        val deltaInput = styledInput(
            "4. Optional 1-day delta",
            "Leave blank to auto-calculate",
            ""
        )
        val autoDateReadingInput = styledInput(
            "5. Log current reading (auto-detects ${formatEpochDay(todayDay)})",
            "Enter reading on any day to calculate avg/day",
            ""
        )

        dialogScroll.addView(box)

        AlertDialog.Builder(this)
            .setView(dialogScroll)
            .setPositiveButton("Save") { _, _ ->
                val newBase = baseInput.text.toString().toFloatOrNull() ?: p.getFloat("base_${meter.id}", 0f)
                val newTarget = (targetInput.text.toString().toFloatOrNull() ?: p.getFloat("target_${meter.id}", 95f))
                    .coerceAtLeast(1f)
                val quickReading = autoDateReadingInput.text.toString().toFloatOrNull()
                val manualCurr = currInput.text.toString().toFloatOrNull() ?: p.getFloat("curr_${meter.id}", 0f)

                val editor = p.edit()
                    .putFloat("base_${meter.id}", newBase)
                    .putFloat("target_${meter.id}", newTarget)

                if (quickReading != null) {
                    val prevLogged = p.getFloat("last_reading_${meter.id}", manualCurr)
                    val prevDay = p.getLong("last_reading_day_${meter.id}", -1L)
                    val deltaUnits = max(0f, quickReading - prevLogged)
                    val daySpan = if (prevDay >= 0L) max(1L, todayDay - prevDay) else elapsedDays.toLong()
                    val computedAvg = if (deltaUnits > 0f) (deltaUnits / daySpan.toFloat()) else p.getFloat("avg_${meter.id}", 0f)

                    editor
                        .putFloat("curr_${meter.id}", quickReading)
                        .putFloat("last_reading_${meter.id}", quickReading)
                        .putLong("last_reading_day_${meter.id}", todayDay)
                        .putFloat("avg_${meter.id}", computedAvg)
                } else {
                    val manualDelta = deltaInput.text.toString().toFloatOrNull()
                    editor.putFloat("curr_${meter.id}", manualCurr)
                    if (manualDelta != null && manualDelta > 0f) {
                        editor
                            .putFloat("avg_${meter.id}", manualDelta)
                            .putFloat("last_reading_${meter.id}", manualCurr)
                            .putLong("last_reading_day_${meter.id}", todayDay)
                    }
                }

                editor.apply()
                refreshUi()
            }
            .setNeutralButton("Reset") { _, _ ->
                p.edit()
                    .remove("base_${meter.id}")
                    .remove("curr_${meter.id}")
                    .remove("last_reading_${meter.id}")
                    .remove("last_reading_day_${meter.id}")
                    .remove("avg_${meter.id}")
                    .putFloat("target_${meter.id}", 95f)
                    .apply()
                refreshUi()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}

private class MeterRingView(
    context: Context,
    private val meter: MeterConfig,
    private val palette: ThemePalette,
    private val consumed: Double,
    private val targetUnits: Double,
    private val daysLeft: Int
) : View(context) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 30f
        color = palette.ringTrack
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 30f
        strokeCap = Paint.Cap.ROUND
        color = meter.accentColor
    }
    private val idPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textPrimary
        textSize = 42f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val daysPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = meter.accentColor
        textSize = 40f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val unitsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        textSize = 32f
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 34f
        val size = min(width, height) - pad * 2
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        val rect = RectF(left, top, left + size, top + size)

        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        val ratio = if (targetUnits > 0.0) min(consumed / targetUnits, 1.0) else 0.0
        canvas.drawArc(rect, -90f, (ratio * 360.0).toFloat(), false, arcPaint)

        val cx = width / 2f
        val cy = height / 2f
        canvas.drawText(meter.id, cx, cy - 42f, idPaint)
        canvas.drawText("${daysLeft}d left", cx, cy + 12f, daysPaint)
        canvas.drawText("${consumed.toInt()} u", cx, cy + 62f, unitsPaint)
    }
}
