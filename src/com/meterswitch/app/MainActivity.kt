package com.meterswitch.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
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
    val label: String,
    val accentColor: Int
)

class MainActivity : Activity() {

    private val meters = listOf(
        MeterConfig("219800", "Meter-1", Color.parseColor("#22C55E")),
        MeterConfig("221900", "Meter 2 Plot", Color.parseColor("#38BDF8")),
        MeterConfig("219700", "Meter 3 Jamshaid", Color.parseColor("#F59E0B"))
    )

    private lateinit var verticalStack: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1120"))
            setPadding(36, 48, 36, 56)
        }

        verticalStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        root.addView(verticalStack)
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
        verticalStack.removeAllViews()

        for (meter in meters) {
            val base = p.getFloat("base_${meter.id}", 0f).toDouble()
            val current = p.getFloat("curr_${meter.id}", 0f).toDouble()
            val targetUnits = p.getFloat("target_${meter.id}", 95f).toDouble().coerceAtLeast(1.0)
            val lastDayDelta = p.getFloat("delta_${meter.id}", 0f).toDouble()

            val consumed = max(0.0, current - base)
            val stopReading = base + targetUnits

            val avgPerDay = when {
                lastDayDelta > 0.0 && consumed > 0.0 -> max(consumed / elapsedDays, lastDayDelta * 0.6)
                consumed > 0.0 -> consumed / elapsedDays
                lastDayDelta > 0.0 -> lastDayDelta
                else -> 0.0
            }

            val remainingUnits = max(0.0, targetUnits - consumed)
            val daysLeft = when {
                remainingUnits <= 0.0 -> 0
                avgPerDay > 0.05 -> ceil(remainingUnits / avgPerDay).toInt()
                else -> 30
            }

            val switchDate = if (avgPerDay > 0.05) formatSwitchDate(daysLeft) else "Tap to set"

            val block = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, 44)
                }
                setOnClickListener { openReadingDialog(meter) }
            }

            val titleView = TextView(this).apply {
                text = meter.label
                textSize = 20f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.42f).apply {
                    setMargins(0, 0, 16, 0)
                }
            }

            val ringView = MeterRingView(
                context = this,
                meter = meter,
                consumed = consumed,
                targetUnits = targetUnits,
                daysLeft = daysLeft
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, 480, 0.58f)
                setOnClickListener { openReadingDialog(meter) }
            }

            block.addView(titleView)
            block.addView(ringView)

            val statsLine = TextView(this).apply {
                text = "Base: ${base.toInt()}  ·  Target: ${targetUnits.toInt()}u  ·  Avg: ${String.format(Locale.US, "%.1f", avgPerDay)}/d  ·  Stop: ${stopReading.toInt()}  ·  $switchDate"
                textSize = 13f
                setTextColor(Color.parseColor("#94A3B8"))
                gravity = Gravity.CENTER
                setPadding(8, 6, 8, 36)
                setOnClickListener { openReadingDialog(meter) }
            }

            verticalStack.addView(block)
            verticalStack.addView(statsLine)
        }
    }

    private fun openReadingDialog(meter: MeterConfig) {
        val p = prefs()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }

        val baseInput = EditText(this).apply {
            hint = "1. Last month baseline reading"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(p.getFloat("base_${meter.id}", 0f).takeIf { it > 0f }?.toString() ?: "")
        }

        val targetInput = EditText(this).apply {
            hint = "2. Units you want to use (default 95)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(p.getFloat("target_${meter.id}", 95f).toInt().toString())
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
        box.addView(targetInput)
        box.addView(currInput)
        box.addView(deltaInput)

        AlertDialog.Builder(this)
            .setTitle("${meter.label} · ${meter.id}")
            .setView(box)
            .setPositiveButton("Save & Calculate") { _, _ ->
                val prevCurr = p.getFloat("curr_${meter.id}", 0f)
                val newBase = baseInput.text.toString().toFloatOrNull() ?: p.getFloat("base_${meter.id}", 0f)
                val newTarget = (targetInput.text.toString().toFloatOrNull() ?: p.getFloat("target_${meter.id}", 95f))
                    .coerceAtLeast(1f)
                val newCurr = currInput.text.toString().toFloatOrNull() ?: prevCurr
                val manualDelta = deltaInput.text.toString().toFloatOrNull()
                val computedDelta = manualDelta ?: max(0f, newCurr - prevCurr)

                p.edit()
                    .putFloat("base_${meter.id}", newBase)
                    .putFloat("target_${meter.id}", newTarget)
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
    private val targetUnits: Double,
    private val daysLeft: Int
) : View(context) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 26f
        color = Color.parseColor("#1E293B")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 26f
        strokeCap = Paint.Cap.ROUND
        color = meter.accentColor
    }
    private val idPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 38f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val daysPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = meter.accentColor
        textSize = 36f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val unitsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        textSize = 30f
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 32f
        val size = min(width, height) - pad * 2
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        val rect = RectF(left, top, left + size, top + size)

        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        val ratio = if (targetUnits > 0.0) min(consumed / targetUnits, 1.0) else 0.0
        canvas.drawArc(rect, -90f, (ratio * 360.0).toFloat(), false, arcPaint)

        val cx = width / 2f
        val cy = height / 2f
        canvas.drawText(meter.id, cx, cy - 38f, idPaint)
        canvas.drawText("${daysLeft}d left", cx, cy + 12f, daysPaint)
        canvas.drawText("${consumed.toInt()} u", cx, cy + 58f, unitsPaint)
    }
}
