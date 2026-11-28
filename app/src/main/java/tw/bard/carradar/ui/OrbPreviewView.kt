package tw.bard.carradar.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.res.ResourcesCompat
import tw.bard.carradar.R
import tw.bard.carradar.overlay.OrbAppearanceResolver

/**
 * Static preview widget inside SettingsActivity showing the floating water-ball
 * and its edge-peel bridge using the exact same OrbAppearanceResolver as LiquidOrbView.
 */
class OrbPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var baseColor: Int = 0xFFDCECE3.toInt()
        set(value) {
            field = value
            invalidate()
        }
    var alphaPct: Int = 92
        set(value) {
            field = value
            invalidate()
        }
    var saturationPct: Int = 100
        set(value) {
            field = value
            invalidate()
        }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141C2A24")
        strokeWidth = dp(1f)
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = runCatching { ResourcesCompat.getFont(context, R.font.jakarta_bold) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
        color = Color.parseColor("#1E293B")
        textSize = dp(20f)
    }

    private val tmpRect = RectF()
    private val sheenRect = RectF()
    private val unifiedPath = Path()
    private val bridgePath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Subtle checkerboard-style backdrop so opacity changes are immediately visible
        val bgRadius = dp(18f)
        tmpRect.set(0f, 0f, w, h)
        bgPaint.shader = LinearGradient(
            0f, 0f, w, h,
            Color.parseColor("#DAE7DF"),
            Color.parseColor("#BFD2C7"),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(tmpRect, bgRadius, bgRadius, bgPaint)

        canvas.save()
        unifiedPath.reset()
        unifiedPath.addRoundRect(tmpRect, bgRadius, bgRadius, Path.Direction.CW)
        canvas.clipPath(unifiedPath)

        val step = dp(16f)
        var gx = step
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += step
        }
        var gy = step
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += step
        }

        val colors = OrbAppearanceResolver.resolve(baseColor, alphaPct, saturationPct, isOverspeed = false)

        // Left: idle small orb; Right: orb with edge-peel bridge attached to right edge
        val r = dp(25f)
        drawSingleOrb(canvas, w * 0.28f, h * 0.5f, r, colors, "68")
        drawPeelingOrb(canvas, w - r - dp(18f), h * 0.5f, w, r, colors, "80")

        canvas.restore()
    }

    private fun drawSingleOrb(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        colors: tw.bard.carradar.overlay.OrbAppearanceColors,
        label: String
    ) {
        shadowPaint.shader = RadialGradient(
            cx, cy + dp(2f), r * 1.18f,
            intArrayOf(colors.shadowColor, Color.TRANSPARENT),
            floatArrayOf(0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy + dp(2f), r * 1.18f, shadowPaint)

        tmpRect.set(cx - r, cy - r, cx + r, cy + r)
        fillPaint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, colors.fillStart, colors.fillEnd, Shader.TileMode.CLAMP)
        canvas.drawOval(tmpRect, fillPaint)

        sheenRect.set(cx - r * 0.68f, cy - r * 0.80f, cx + r * 0.48f, cy - r * 0.14f)
        sheenPaint.shader = LinearGradient(sheenRect.left, sheenRect.top, sheenRect.left, sheenRect.bottom, colors.sheenTop, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawOval(sheenRect, sheenPaint)

        strokePaint.color = colors.strokeColor
        canvas.drawOval(tmpRect, strokePaint)

        val fm = speedPaint.fontMetrics
        canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) * 0.5f, speedPaint)
    }

    private fun drawPeelingOrb(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        wallX: Float,
        r: Float,
        colors: tw.bard.carradar.overlay.OrbAppearanceColors,
        label: String
    ) {
        shadowPaint.shader = RadialGradient(
            cx, cy + dp(2f), r * 1.18f,
            intArrayOf(colors.shadowColor, Color.TRANSPARENT),
            floatArrayOf(0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy + dp(2f), r * 1.18f, shadowPaint)

        tmpRect.set(cx - r, cy - r, cx + r, cy + r)
        unifiedPath.reset()
        unifiedPath.addOval(tmpRect, Path.Direction.CW)

        val footHalfH = r * 0.70f
        val neckPinchY = r * 0.36f
        val midX = (wallX + cx) * 0.5f
        bridgePath.reset()
        bridgePath.moveTo(cx, cy - r * 0.78f)
        bridgePath.quadTo(midX, cy - neckPinchY, wallX, cy - footHalfH)
        bridgePath.lineTo(wallX, cy + footHalfH)
        bridgePath.quadTo(midX, cy + neckPinchY, cx, cy + r * 0.78f)
        bridgePath.close()
        unifiedPath.op(bridgePath, Path.Op.UNION)

        fillPaint.shader = LinearGradient(cx - r, cy - r, wallX, cy + r, colors.fillStart, colors.fillEnd, Shader.TileMode.CLAMP)
        canvas.drawPath(unifiedPath, fillPaint)

        sheenRect.set(cx - r * 0.68f, cy - r * 0.80f, cx + r * 0.48f, cy - r * 0.14f)
        sheenPaint.shader = LinearGradient(sheenRect.left, sheenRect.top, sheenRect.left, sheenRect.bottom, colors.sheenTop, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.save()
        canvas.clipPath(unifiedPath)
        canvas.drawOval(sheenRect, sheenPaint)
        canvas.restore()

        strokePaint.color = colors.strokeColor
        canvas.drawPath(unifiedPath, strokePaint)

        val fm = speedPaint.fontMetrics
        canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) * 0.5f, speedPaint)
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
}
