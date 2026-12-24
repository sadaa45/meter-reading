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
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class MeterConfig(
    val id: String,
    val title: String,
    val accentColor: Int,
    val isSharedPool: Boolean
)

class MainActivity : Activity() {

    private val meters = listOf(
        MeterConfig("219800", "Meter 1 · House", Color.parseColor("#22C55E"), true),
        MeterConfig("221900", "Meter 2 · Plot", Color.parseColor("#38BDF8"), true),
        MeterConfig("219700", "Meter 3 · Jamshaid", Color.parseColor("#F59E0B"), false)
    )

    private lateinit var summaryBanner: TextView
    private lateinit var cardsContainer: LinearLayout
    private lateinit var detailsContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1120"))
            setPadding(36, 48, 36, 48)
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val header = TextView(this).apply {
            text = "MeterSwitch · 95-Unit Guard"
            textSize = 24f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        column.addView(header)

        summaryBanner = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, 12, 0, 24)
        }
        column.addView(summaryBanner)

        cardsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        column.addView(cardsContainer)

        detailsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 28, 0, 0)
        }
        column.addView(detailsContainer)

        root.addView(column)
        setContentView(root)
        refreshUi()
    }

    private fun prefs() = getSharedPreferences("meterswitch_prefs", Context.MODE_PRIVATE)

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

    private fun refreshUi() {
        val p = prefs()
        val elapsedDays = daysSinceLastEighth()

        cardsContainer.removeAllViews()
        detailsContainer.removeAllViews()

        var bestMeter: MeterConfig? = null
        var bestDaysLeft = -1

        for (meter in meters) {
            val base = p.getFloat("base_${meter.id}", 0f).toDouble()
            val current = p.getFloat("curr_${meter.id}", 0f).toDouble()
            val lastDayDelta = p.getFloat("delta_${meter.id}", 0f).toDouble()

            val consumed = max(0.0, current - base)
            val avgPerDay = when {
                lastDayDelta > 0.0 && consumed > 0.0 -> (consumed / elapsedDays).coerceAtLeast(lastDayDelta * 0.6)
                consumed > 0.0 -> consumed / elapsedDays
                else -> 0.0
            }
            val remainingTo95 = max(0.0, 95.0 - consumed)
            val daysLeft = when {
                remainingTo95 <= 0.0 -> 0
                avgPerDay > 0.05 -> ceil(remainingTo95 / avgPerDay).toInt()
                else -> 30
            }
            val switchDateText = if (avgPerDay > 0.05) formatSwitchDate(daysLeft) else "Add reading"

            if (meter.isSharedPool && daysLeft > bestDaysLeft) {
                bestDaysLeft = daysLeft
                bestMeter = meter
            }

            val ring = MeterRingView(this, meter, consumed, daysLeft).apply {
                layoutParams = LinearLayout.LayoutParams(0, 340, 1f).apply {
                    setMargins(8, 0, 8, 0)
                }
                setOnClickListener { openReadingDialog(meter) }
            }
            cardsContainer.addView(ring)

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#111827"))
                    cornerRadius = 24f
                }
                setPadding(28, 22, 28, 22)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, 18) }
                setOnClickListener { openReadingDialog(meter) }
            }

            val title = TextView(this).apply {
                text = "${meter.title} (${meter.id})"
                textSize = 16f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
            }
            val sub = TextView(this).apply {
                text = "Base: ${base.toInt()} · Now: ${current.toInt()} · Consumed: ${consumed.toInt()}/95 · Change: $switchDateText"
                textSize = 13f
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(0, 6, 0, 0)
            }
            row.addView(title)
            row.addView(sub)
            detailsContainer.addView(row)
        }

        val recText = bestMeter?.let {
            "Cycle resets 8th · Use ${it.id} (${it.title}) longest (~$bestDaysLeft d left to 95u). Tap any circle to update."
        } ?: "Cycle resets 8th · Tap any circle to update."
        summaryBanner.text = recText
    }

    private fun openReadingDialog(meter: MeterConfig) {
        val p = prefs()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }

        val baseInput = EditText(this).apply {
            hint = "One-time previous/baseline reading"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(p.getFloat("base_${meter.id}", 0f).takeIf { it > 0f }?.toString() ?: "")
        }
        val currInput = EditText(this).apply {
            hint = "Current meter reading"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(p.getFloat("curr_${meter.id}", 0f).takeIf { it > 0f }?.toString() ?: "")
        }
        val deltaInput = EditText(this).apply {
            hint = "Optional 1-day units added today"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }

        box.addView(baseInput)
        box.addView(currInput)
        box.addView(deltaInput)

        AlertDialog.Builder(this)
            .setTitle("${meter.title} · ${meter.id}")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val prevCurr = p.getFloat("curr_${meter.id}", 0f)
                val newBase = baseInput.text.toString().toFloatOrNull() ?: p.getFloat("base_${meter.id}", 0f)
                val newCurr = currInput.text.toString().toFloatOrNull() ?: prevCurr
                val manualDelta = deltaInput.text.toString().toFloatOrNull()
                val computedDelta = manualDelta ?: max(0f, newCurr - prevCurr)

                p.edit()
                    .putFloat("base_${meter.id}", newBase)
                    .putFloat("curr_${meter.id}", newCurr)
                    .putFloat("delta_${meter.id}", computedDelta)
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
    private val consumed: Double,
    private val daysLeft: Int
) : View(context) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 18f
        color = Color.parseColor("#1E293B")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 18f
        strokeCap = Paint.Cap.ROUND
        color = meter.accentColor
    }
    private val idPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 30f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val daysPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = meter.accentColor
        textSize = 28f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val unitsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        textSize = 23f
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 22f
        val size = min(width, height) - pad * 2
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        val rect = RectF(left, top, left + size, top + size)

        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        val sweep = (min(consumed, 95.0) / 95.0 * 360.0).toFloat()
        canvas.drawArc(rect, -90f, sweep, false, arcPaint)

        val cx = width / 2f
        val cy = height / 2f
        canvas.drawText(meter.id, cx, cy - 28f, idPaint)
        canvas.drawText("${daysLeft}d left", cx, cy + 12f, daysPaint)
        canvas.drawText("${consumed.toInt()} u", cx, cy + 46f, unitsPaint)
    }
}
