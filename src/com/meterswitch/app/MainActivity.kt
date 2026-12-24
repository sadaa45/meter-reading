package com.meterswitch.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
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

private data class MeterSnapshot(
    val config: MeterConfig,
    val base: Double,
    val current: Double,
    val target: Double,
    val consumed: Double,
    val avgPerDay: Double,
    val daysLeft: Int,
    val stopReading: Double,
    val lastStamp: String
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
    val primaryAccent: Int,
    val secondaryAccent: Int,
    val tertiaryAccent: Int
)

class MainActivity : Activity() {

    private val sage = Color.parseColor("#A8B09A")
    private val olive = Color.parseColor("#747A5A")
    private val cream = Color.parseColor("#F2EDE2")
    private val sand = Color.parseColor("#D8C6A9")
    private val taupe = Color.parseColor("#A69682")
    private val darkBrown = Color.parseColor("#4E4035")

    private lateinit var meters: List<MeterConfig>
    private lateinit var rootScroll: ScrollView
    private lateinit var verticalStack: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val palette = currentPalette()
        meters = listOf(
            MeterConfig("219800", "Meter-1", palette.primaryAccent),
            MeterConfig("221900", "Meter 2 Plot", palette.secondaryAccent),
            MeterConfig("219700", "Meter 3 Jamshaid", palette.tertiaryAccent)
        )

        rootScroll = ScrollView(this).apply {
            setPadding(34, 46, 34, 56)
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

    private fun formatTimestamp(millis: Long): String {
        return SimpleDateFormat("EEE, MMM d · hh:mm a", Locale.US).format(Date(millis))
    }

    private fun formatSwitchDate(daysLeft: Int): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, daysLeft) }
        return SimpleDateFormat("EEE, MMM d", Locale.US).format(cal.time)
    }

    private fun currentPalette(): ThemePalette {
        val isDark = prefs().getBoolean("dark_theme", true)
        return if (isDark) {
            ThemePalette(
                isDark = true,
                bg = Color.parseColor("#141210"),
                cardBg = Color.parseColor("#1E1A17"),
                inputBg = Color.parseColor("#2A2420"),
                border = Color.parseColor("#3D352E"),
                textPrimary = cream,
                textSecondary = sand,
                ringTrack = Color.parseColor("#332C26"),
                buttonFace = olive,
                buttonShadow = darkBrown,
                buttonText = cream,
                primaryAccent = sage,
                secondaryAccent = sand,
                tertiaryAccent = taupe
            )
        } else {
            ThemePalette(
                isDark = false,
                bg = cream,
                cardBg = Color.parseColor("#FAF7F2"),
                inputBg = Color.parseColor("#EAE3D7"),
                border = taupe,
                textPrimary = darkBrown,
                textSecondary = olive,
                ringTrack = Color.parseColor("#E3DACB"),
                buttonFace = darkBrown,
                buttonShadow = Color.parseColor("#2E251E"),
                buttonText = cream,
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

    private fun loadHistory(meterId: String): MutableList<Pair<Long, Double>> {
        val raw = prefs().getString("history_$meterId", "") ?: ""
        if (raw.isBlank()) return mutableListOf()
        return raw.split(";")
            .mapNotNull { entry ->
                val parts = entry.split(":")
                if (parts.size == 2) {
                    val t = parts[0].toLongOrNull()
                    val v = parts[1].toDoubleOrNull()
                    if (t != null && v != null) Pair(t, v) else null
                } else null
            }
            .toMutableList()
    }

    private fun saveHistory(meterId: String, entries: List<Pair<Long, Double>>) {
        val trimmed = entries.takeLast(30)
        val serialized = trimmed.joinToString(";") { "${it.first}:${it.second}" }
        prefs().edit().putString("history_$meterId", serialized).apply()
    }

    private fun computeAvgPerDay(meterId: String, consumed: Double, elapsedDays: Int): Double {
        val history = loadHistory(meterId)
        if (history.size >= 2) {
            val first = history.first()
            val last = history.last()
            val spanDays = max(0.25, (last.first - first.first) / 86_400_000.0)
            val delta = max(0.0, last.second - first.second)
            if (delta > 0.0) return delta / spanDays
        }
        val manualAvg = prefs().getFloat("avg_${meterId}", 0f).toDouble()
        if (manualAvg > 0.0) return manualAvg
        return if (consumed > 0.0) consumed / elapsedDays else 0.0
    }

    private fun snapshotFor(meter: MeterConfig, elapsedDays: Int): MeterSnapshot {
        val p = prefs()
        val base = p.getFloat("base_${meter.id}", 0f).toDouble()
        val current = p.getFloat("curr_${meter.id}", 0f).toDouble()
        val target = p.getFloat("target_${meter.id}", 95f).toDouble().coerceAtLeast(1.0)
        val consumed = max(0.0, current - base)
        val avgPerDay = computeAvgPerDay(meter.id, consumed, elapsedDays)
        val remaining = max(0.0, target - consumed)
        val daysLeft = when {
            remaining <= 0.0 -> 0
            avgPerDay > 0.05 -> ceil(remaining / avgPerDay).toInt()
            else -> 30
        }
        val history = loadHistory(meter.id)
        val lastStamp = history.lastOrNull()?.first?.let { formatTimestamp(it) } ?: "Not logged yet"
        return MeterSnapshot(
            config = meter,
            base = base,
            current = current,
            target = target,
            consumed = consumed,
            avgPerDay = avgPerDay,
            daysLeft = daysLeft,
            stopReading = base + target,
            lastStamp = lastStamp
        )
    }

    private fun roundedBg(fillColor: Int, strokeColor: Int? = null, radius: Float = 32f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            cornerRadius = radius
            if (strokeColor != null) setStroke(2, strokeColor)
        }
    }

    private fun poppedButtonBg(faceColor: Int, shadowColor: Int, radius: Float = 28f): StateListDrawable {
        val normalShadow = GradientDrawable().apply {
            setColor(shadowColor)
            cornerRadius = radius
        }
        val normalFace = GradientDrawable().apply {
            setColor(faceColor)
            cornerRadius = radius
        }
        val normalLayer = LayerDrawable(arrayOf(normalShadow, normalFace)).apply {
            setLayerInset(1, 0, 0, 0, 8)
        }

        val pressedFace = GradientDrawable().apply {
            setColor(shadowColor)
            cornerRadius = radius
        }
        val pressedLayer = LayerDrawable(arrayOf(pressedFace)).apply {
            setLayerInset(0, 0, 6, 0, 0)
        }

        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedLayer)
            addState(intArrayOf(), normalLayer)
        }
    }

    private fun refreshUi() {
        val p = prefs()
        val palette = currentPalette()
        meters = listOf(
            MeterConfig("219800", "Meter-1", palette.primaryAccent),
            MeterConfig("221900", "Meter 2 Plot", palette.secondaryAccent),
            MeterConfig("219700", "Meter 3 Jamshaid", palette.tertiaryAccent)
        )

        val elapsedDays = daysSinceLastEighth()
        val snapshots = meters.map { snapshotFor(it, elapsedDays) }

        rootScroll.setBackgroundColor(palette.bg)
        verticalStack.removeAllViews()

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 24)
            }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "MeterSwitch"
            textSize = 26f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(this).apply {
            text = "95u safety · 8th reset"
            textSize = 13f
            setTextColor(palette.textSecondary)
        })

        val themeButton = Button(this).apply {
            text = if (palette.isDark) "Light" else "Dark"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            background = poppedButtonBg(palette.buttonFace, palette.buttonShadow, 26f)
            setTextColor(palette.buttonText)
            elevation = 10f
            stateListAnimator = null
            setPadding(34, 18, 34, 24)
            setOnClickListener {
                p.edit().putBoolean("dark_theme", !palette.isDark).apply()
                refreshUi()
            }
        }

        headerRow.addView(titleCol)
        headerRow.addView(themeButton)
        verticalStack.addView(headerRow)

        val chartCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.cardBg, palette.border, 36f)
            elevation = 8f
            setPadding(24, 22, 24, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 28)
            }
        }
        chartCard.addView(TextView(this).apply {
            text = "Meter Comparison"
            textSize = 15f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(4, 0, 0, 12)
        })
        chartCard.addView(MeterComparisonChartView(this, snapshots, palette).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                310
            )
        })
        verticalStack.addView(chartCard)

        for (snap in snapshots) {
            val meter = snap.config
            val rowCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = poppedButtonBg(palette.cardBg, palette.border, 40f)
                elevation = 8f
                stateListAnimator = null
                setPadding(22, 24, 28, 30)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, 28)
                }
                setOnClickListener { openReadingDialog(meter) }
            }

            val ringView = MeterRingView(
                context = this,
                meter = meter,
                palette = palette,
                consumed = snap.consumed,
                targetUnits = snap.target,
                daysLeft = snap.daysLeft
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, 540, 0.58f)
                setOnClickListener { openReadingDialog(meter) }
            }

            val labelColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.42f).apply {
                    setMargins(22, 0, 0, 0)
                }
            }

            labelColumn.addView(TextView(this).apply {
                text = meter.label
                textSize = 22f
                setTextColor(palette.textPrimary)
                typeface = Typeface.DEFAULT_BOLD
            })

            labelColumn.addView(TextView(this).apply {
                text = meter.id
                textSize = 16f
                setTextColor(meter.accentColor)
                typeface = Typeface.MONOSPACE
                setPadding(0, 8, 0, 0)
            })

            rowCard.addView(ringView)
            rowCard.addView(labelColumn)
            verticalStack.addView(rowCard)
        }
    }

    private fun openReadingDialog(meter: MeterConfig) {
        val p = prefs()
        val palette = currentPalette()
        val elapsedDays = daysSinceLastEighth()
        val nowMillis = Calendar.getInstance().timeInMillis
        val snap = snapshotFor(meter, elapsedDays)

        val dialogScroll = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            setPadding(34, 28, 34, 18)
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        box.addView(TextView(this).apply {
            text = meter.label
            textSize = 23f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
        })
        box.addView(TextView(this).apply {
            text = "Meter ID · ${meter.id}"
            textSize = 14f
            setTextColor(meter.accentColor)
            typeface = Typeface.MONOSPACE
            setPadding(0, 4, 0, 18)
        })

        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.cardBg, meter.accentColor, 28f)
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 22)
            }
        }

        fun statRow(label: String, value: String, valueColor: Int = palette.textPrimary) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 6, 0, 6)
            }
            line.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(palette.textSecondary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            line.addView(TextView(this).apply {
                text = value
                textSize = 14f
                setTextColor(valueColor)
                typeface = Typeface.DEFAULT_BOLD
            })
            statsCard.addView(line)
        }

        val switchDate = if (snap.avgPerDay > 0.05) formatSwitchDate(snap.daysLeft) else "Add reading"
        statRow("Consumed", "${snap.consumed.toInt()} / ${snap.target.toInt()} u", meter.accentColor)
        statRow("Daily average", "${String.format(Locale.US, "%.2f", snap.avgPerDay)} u/day")
        statRow("Stop reading", "${snap.stopReading.toInt()}")
        statRow("Change by", "$switchDate (${snap.daysLeft} d)")
        statRow("Last logged", snap.lastStamp)
        box.addView(statsCard)

        fun styledInput(caption: String, hintText: String, initialValue: String): EditText {
            box.addView(TextView(this).apply {
                text = caption
                textSize = 13f
                setTextColor(palette.textSecondary)
                setPadding(4, 10, 0, 6)
            })
            return EditText(this).apply {
                hint = hintText
                setHintTextColor(palette.textSecondary)
                setTextColor(palette.textPrimary)
                background = roundedBg(palette.inputBg, palette.border, 22f)
                setPadding(24, 18, 24, 18)
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(initialValue)
            }.also { box.addView(it) }
        }

        val baseInput = styledInput(
            "1. Baseline (last month reading)",
            "e.g. 14200",
            if (snap.base > 0.0) snap.base.toInt().toString() else ""
        )
        val targetInput = styledInput(
            "2. Target units to use",
            "Default 95",
            snap.target.toInt().toString()
        )
        val currInput = styledInput(
            "3. Current meter reading",
            "Enter latest reading",
            if (snap.current > 0.0) snap.current.toInt().toString() else ""
        )
        val deltaInput = styledInput(
            "4. Optional 1-day delta",
            "Leave blank to auto-calculate",
            ""
        )
        val autoDateReadingInput = styledInput(
            "5. Random-day reading (auto-date: ${formatTimestamp(nowMillis)})",
            "Enter reading now — app detects today's date",
            ""
        )

        dialogScroll.addView(box)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogScroll)
            .create()

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(24, 16, 24, 24)
            setBackgroundColor(palette.bg)
        }

        fun makeActionBtn(label: String, face: Int, shadow: Int, textCol: Int, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = label
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                background = poppedButtonBg(face, shadow, 22f)
                setTextColor(textCol)
                elevation = 8f
                stateListAnimator = null
                setPadding(26, 14, 26, 20)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(10, 0, 0, 0) }
                setOnClickListener {
                    onClick()
                    dialog.dismiss()
                }
            }
        }

        actionsRow.addView(makeActionBtn("Reset", palette.inputBg, palette.border, palette.textSecondary) {
            p.edit()
                .remove("base_${meter.id}")
                .remove("curr_${meter.id}")
                .remove("avg_${meter.id}")
                .remove("history_${meter.id}")
                .putFloat("target_${meter.id}", 95f)
                .apply()
            refreshUi()
        })

        actionsRow.addView(makeActionBtn("Cancel", palette.cardBg, palette.border, palette.textPrimary) {})

        actionsRow.addView(makeActionBtn("Save", palette.buttonFace, palette.buttonShadow, palette.buttonText) {
            val newBase = baseInput.text.toString().toFloatOrNull() ?: p.getFloat("base_${meter.id}", 0f)
            val newTarget = (targetInput.text.toString().toFloatOrNull() ?: p.getFloat("target_${meter.id}", 95f))
                .coerceAtLeast(1f)
            val randomDayReading = autoDateReadingInput.text.toString().toDoubleOrNull()
            val manualCurr = currInput.text.toString().toFloatOrNull() ?: p.getFloat("curr_${meter.id}", 0f)

            val editor = p.edit()
                .putFloat("base_${meter.id}", newBase)
                .putFloat("target_${meter.id}", newTarget)

            val updatedHistory = loadHistory(meter.id)
            if (randomDayReading != null) {
                if (updatedHistory.isEmpty() && manualCurr > 0f) {
                    val seedTime = max(0L, nowMillis - elapsedDays * 86_400_000L)
                    updatedHistory.add(Pair(seedTime, manualCurr.toDouble()))
                }
                updatedHistory.add(Pair(nowMillis, randomDayReading))
                saveHistory(meter.id, updatedHistory)
                editor.putFloat("curr_${meter.id}", randomDayReading.toFloat())
            } else {
                val manualDelta = deltaInput.text.toString().toFloatOrNull()
                editor.putFloat("curr_${meter.id}", manualCurr)
                if (manualDelta != null && manualDelta > 0f) {
                    editor.putFloat("avg_${meter.id}", manualDelta)
                }
            }
            editor.apply()
            refreshUi()
        })

        box.addView(actionsRow)
        dialog.window?.setBackgroundDrawable(roundedBg(palette.bg, palette.border, 36f))
        dialog.show()
    }
}

private class MeterComparisonChartView(
    context: Context,
    private val snapshots: List<MeterSnapshot>,
    private val palette: ThemePalette
) : View(context) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.ringTrack
    }
    private val limitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        strokeWidth = 3f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        textSize = 26f
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textPrimary
        textSize = 28f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (snapshots.isEmpty()) return

        val topPad = 42f
        val bottomPad = 56f
        val chartHeight = max(40f, height - topPad - bottomPad)
        val maxScale = max(100.0, snapshots.maxOf { max(it.target, it.consumed) })

        val refTarget = snapshots.first().target
        val refY = topPad + chartHeight * (1f - (refTarget / maxScale).toFloat())
        canvas.drawLine(12f, refY, width - 12f, refY, limitPaint)

        val slotWidth = width.toFloat() / snapshots.size
        val barWidth = min(130f, slotWidth * 0.56f)

        snapshots.forEachIndexed { i, snap ->
            val cx = slotWidth * i + slotWidth / 2f
            val left = cx - barWidth / 2f
            val right = cx + barWidth / 2f

            canvas.drawRoundRect(RectF(left, topPad, right, topPad + chartHeight), 26f, 26f, trackPaint)

            val ratio = (snap.consumed / maxScale).coerceIn(0.0, 1.0).toFloat()
            val barTop = topPad + chartHeight * (1f - ratio)
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = snap.config.accentColor }
            canvas.drawRoundRect(RectF(left, barTop, right, topPad + chartHeight), 26f, 26f, barPaint)

            canvas.drawText("${snap.consumed.toInt()}u", cx, max(28f, barTop - 10f), valuePaint)
            canvas.drawText(snap.config.label.substringBefore(" "), cx, height - 14f, labelPaint)
        }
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
