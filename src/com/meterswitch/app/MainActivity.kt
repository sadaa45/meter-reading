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
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
    val stopReading: Double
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
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun buildMeters(palette: ThemePalette) = listOf(
        MeterConfig("219800", "Meter-1", palette.primaryAccent),
        MeterConfig("221900", "Meter 2 Plot", palette.secondaryAccent),
        MeterConfig("219700", "Meter 3 Jamshaid", palette.tertiaryAccent)
    )

    private fun prefs() = getSharedPreferences("meterswitch_prefs", Context.MODE_PRIVATE)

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

    private fun snapshotFor(meter: MeterConfig, elapsedDays: Int): MeterSnapshot {
        val p = prefs()
        val base = p.getFloat("base_${meter.id}", 0f).toDouble()
        val current = p.getFloat("curr_${meter.id}", base.toFloat()).toDouble()
        val target = p.getFloat("target_${meter.id}", 95f).toDouble().coerceAtLeast(1.0)
        val savedAvg = p.getFloat("avg_${meter.id}", -1f).toDouble()

        val consumed = max(0.0, current - base)
        val avgPerDay = when {
            savedAvg >= 0.0 -> savedAvg
            consumed > 0.0 -> consumed / elapsedDays
            else -> 0.0
        }
        val remaining = max(0.0, target - consumed)
        val daysLeft = when {
            remaining <= 0.0 -> 0
            avgPerDay > 0.05 -> ceil(remaining / avgPerDay).toInt()
            else -> 30
        }
        return MeterSnapshot(
            config = meter,
            base = base,
            current = current,
            target = target,
            consumed = consumed,
            avgPerDay = avgPerDay,
            daysLeft = daysLeft,
            stopReading = base + target
        )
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

    private fun refreshUi() {
        val p = prefs()
        val palette = currentPalette()
        meters = buildMeters(palette)

        val elapsedDays = daysSinceLastEighth()
        val snapshots = meters.map { snapshotFor(it, elapsedDays) }
        val screenW = resources.displayMetrics.widthPixels
        val ringSize = (screenW * 0.44f).toInt().coerceIn(dp(140), dp(220))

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

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "MeterSwitch"
            textSize = 25f
            setTextColor(palette.textPrimary)
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(this).apply {
            text = "Auto-saved · 8th cycle"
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
            setPadding(dp(20), dp(10), dp(20), dp(14))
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
            background = roundedBg(palette.cardBg, palette.border, 22)
            elevation = dp(3).toFloat()
            setPadding(dp(14), dp(14), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(18)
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
                dp(156)
            )
        })
        verticalStack.addView(chartCard)

        for (snap in snapshots) {
            val meter = snap.config
            val rowCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = poppedButtonBg(palette.cardBg, palette.border, 24, 5)
                elevation = dp(4).toFloat()
                stateListAnimator = null
                setPadding(dp(12), dp(14), dp(16), dp(19))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(16)
                }
                setOnClickListener { openReadingDialog(meter) }
            }

            val ringView = MeterRingView(
                context = this,
                meter = meter,
                palette = palette,
                consumed = snap.consumed,
                targetUnits = snap.target,
                daysLeft = snap.daysLeft,
                density = resources.displayMetrics.density
            ).apply {
                layoutParams = LinearLayout.LayoutParams(ringSize, ringSize)
                setOnClickListener { openReadingDialog(meter) }
            }

            val labelColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = dp(14)
                }
            }

            labelColumn.addView(TextView(this).apply {
                text = meter.label
                textSize = 20f
                setTextColor(palette.textPrimary)
                typeface = Typeface.DEFAULT_BOLD
            })

            labelColumn.addView(TextView(this).apply {
                text = meter.id
                textSize = 15f
                setTextColor(meter.accentColor)
                typeface = Typeface.MONOSPACE
                setPadding(0, dp(4), 0, 0)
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
            text = "AUTO-SAVED"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.buttonText)
            background = roundedBg(palette.buttonFace, null, 10)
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
        val switchVal = TextView(this).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.textPrimary) }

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
        addStatRow("Change by", switchVal)
        box.addView(statsCard)

        fun updateStatsCard() {
            snap = snapshotFor(meter, elapsedDays)
            consumedVal.text = "${snap.consumed.toInt()} / ${snap.target.toInt()} u"
            consumedVal.setTextColor(meter.accentColor)
            avgVal.text = "${String.format(Locale.US, "%.2f", snap.avgPerDay)} u/day"
            stopVal.text = "${snap.stopReading.toInt()}"
            val dateStr = if (snap.avgPerDay > 0.05) formatSwitchDate(snap.daysLeft) else "Set baseline & avg"
            switchVal.text = "$dateStr (${snap.daysLeft}d)"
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

                autoBadge.text = "SAVED"
                updateStatsCard()
                refreshUi()
            }
        }

        baseInput.addTextChangedListener(autoSaveWatcher)
        targetInput.addTextChangedListener(autoSaveWatcher)
        avgInput.addTextChangedListener(autoSaveWatcher)

        updateStatsCard()

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(18) }
        }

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
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                background = poppedButtonBg(face, shadow, 14, 4)
                setTextColor(textCol)
                elevation = dp(4).toFloat()
                stateListAnimator = null
                setPadding(dp(12), dp(10), dp(12), dp(14))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
                setOnClickListener { onClick() }
            }
        }

        actionsRow.addView(makeActionBtn("Clear", palette.clearFace, palette.clearShadow, cream) {
            p.edit()
                .remove("curr_${meter.id}")
                .remove("avg_${meter.id}")
                .apply()
            updatingInputs = true
            avgInput.setText("")
            updatingInputs = false
            autoBadge.text = "CLEARED"
            updateStatsCard()
            refreshUi()
        })

        actionsRow.addView(makeActionBtn("Reset", palette.resetFace, palette.resetShadow, cream) {
            p.edit()
                .remove("base_${meter.id}")
                .remove("curr_${meter.id}")
                .remove("avg_${meter.id}")
                .putFloat("target_${meter.id}", 95f)
                .apply()
            updatingInputs = true
            baseInput.setText("")
            targetInput.setText("95")
            avgInput.setText("")
            updatingInputs = false
            autoBadge.text = "RESET"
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
        color = meter.accentColor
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
        canvas.drawText("${daysLeft}d left", cx, cy + dp(4f), daysPaint)
        canvas.drawText("${consumed.toInt()} u", cx, cy + dp(22f), unitsPaint)
    }
}
