package com.hero.ledger

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView

/** تفضيلات الاهتزاز والصوت — من الإعدادات، والافتراضي شغال. */
object UiPrefs {
    private const val PREFS = "hero_ledger"

    fun vibrationOn(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("vibration_on", true)

    fun soundOn(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("sound_on", true)

    /** ألوان خلفية الموبايل الديناميكية — مقفولة افتراضياً لصالح هوية العلامة. */
    fun dynamicColorsOn(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("dynamic_colors", false)

    fun setDynamicColors(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("dynamic_colors", on).apply()
    }

    fun setVibration(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("vibration_on", on).apply()
    }

    fun setSound(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("sound_on", on).apply()
    }
}

/**
 * الـ«vibe»: اهتزاز وصوت خفيف وحركة للأزرار والحفظ والأخطاء —
 * كل دوسة ليها رد فعل محسوس، وكلها قابلة للإيقاف من الإعدادات.
 */
object Vibe {

    private fun vibrator(context: Context): Vibrator? =
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    private fun buzz(context: Context, pattern: LongArray, amplitudes: IntArray? = null) {
        if (!UiPrefs.vibrationOn(context)) return
        try {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= 26) {
                val effect = if (amplitudes != null && v.hasAmplitudeControl()) {
                    VibrationEffect.createWaveform(pattern, amplitudes, -1)
                } else {
                    VibrationEffect.createWaveform(pattern, -1)
                }
                v.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, -1)
            }
        } catch (_: Exception) {
        }
    }

    /** نبضة خفيفة مع دوسة زرار أو شريحة. */
    fun tick(context: Context) =
        buzz(context, longArrayOf(0, 14), intArrayOf(0, 90))

    /** نمط نجاح: نبضتين طالعين + صوت تأكيد خفيف. */
    fun success(context: Context) {
        buzz(context, longArrayOf(0, 45, 70, 80), intArrayOf(0, 140, 0, 200))
        tone(context, ToneGenerator.TONE_PROP_ACK, 160)
    }

    /** اهتزاز خطأ واضح. */
    fun error(context: Context) {
        buzz(context, longArrayOf(0, 80, 60, 80), intArrayOf(0, 220, 0, 220))
        tone(context, ToneGenerator.TONE_PROP_NACK, 180)
    }

    /** صوت حذف خفيف. */
    fun delete(context: Context) {
        buzz(context, longArrayOf(0, 30, 50, 30), intArrayOf(0, 160, 0, 110))
        tone(context, ToneGenerator.TONE_PROP_BEEP, 90)
    }

    private var toneGenerator: ToneGenerator? = null

    private fun tone(context: Context, toneType: Int, durationMs: Int) {
        if (!UiPrefs.soundOn(context)) return
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
            }
            toneGenerator?.startTone(toneType, durationMs)
        } catch (_: Exception) {
        }
    }

    /**
     * حركة ضغطة الزرار: يصغر سنة وهو مدوس ويرجع بنطة خفيفة، مع نبضة.
     * لا يستهلك اللمسة — الـ click والـ ripple شغالين عادي.
     */
    fun pressable(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    tick(v.context)
                    v.animate().scaleX(0.955f).scaleY(0.955f)
                        .setDuration(90).setInterpolator(DecelerateInterpolator()).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(220).setInterpolator(OvershootInterpolator(2.2f)).start()
                }
            }
            false
        }
    }

    /** عدّ تصاعدي للإجمالي لما يتغير. */
    fun countUp(textView: TextView, from: Long, to: Long, format: (Long) -> String) {
        if (from == to) {
            textView.text = format(to)
            return
        }
        val animator = ValueAnimator.ofFloat(from.toFloat(), to.toFloat()).apply {
            duration = 650
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                textView.text = format((anim.animatedValue as Float).toLong())
            }
        }
        animator.start()
    }

    /** دخول ناعم لعنصر: شفافية + طلوع بسيط. */
    fun fadeSlideIn(view: View, delayMs: Long = 0) {
        view.alpha = 0f
        view.translationY = Ui.dp(view.context, 18).toFloat()
        view.animate().alpha(1f).translationY(0f)
            .setStartDelay(delayMs)
            .setDuration(380)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }
}

/**
 * حلقات نابضة حوالين الميكروفون أثناء الاستماع — تكبر مع مستوى الصوت.
 */
class PulseRingsView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dp(context, 3).toFloat()
    }
    private var phase = 0f
    private var level = 0f // 0..1 من مستوى الصوت
    private var animator: ValueAnimator? = null
    var ringColor: Int = 0
        set(value) {
            field = value
            paint.color = value
            invalidate()
        }

    fun start() {
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600
            repeatCount = ValueAnimator.INFINITE
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stop() {
        animator?.cancel()
        animator = null
        level = 0f
        invalidate()
    }

    fun setLevel(value: Float) {
        level = value.coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (animator == null) return
        val cx = width / 2f
        val cy = height / 2f
        val maxR = minOf(width, height) / 2f
        val boost = 0.75f + level * 0.45f
        for (i in 0..2) {
            val p = (phase + i / 3f) % 1f
            val radius = maxR * (0.32f + 0.68f * p) * boost
            paint.alpha = ((1f - p) * 150).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, radius, paint)
        }
    }
}
