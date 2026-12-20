package com.hero.ledger

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * شاشة قفل التطبيق: شعار، نقاط PIN، لوحة أرقام كبيرة، وبصمة لو مفعّلة.
 * المحتوى مخفي من لقطة الشاشات الأخيرة (FLAG_SECURE).
 */
class LockActivity : Activity() {

    private lateinit var dotsText: TextView
    private lateinit var statusText: TextView
    private lateinit var fingerprintButton: Button
    private var entered = StringBuilder()
    private val handler = Handler(Looper.getMainLooper())
    private var cancellationSignal: CancellationSignal? = null
    private var biometricPromptShowing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.layoutDirection = Lang.direction(this)
        if (!AppLockSettings.enabled(this)) {
            unlockAndFinish()
            return
        }
        setContentView(buildLayout())
        updateDots()
        updateLockoutStatus()
        // بصمة تلقائياً عند الفتح لو مفعّلة ومتاحة
        if (AppLockSettings.fingerprintEnabled(this) && biometricAvailable()) {
            handler.postDelayed({ promptFingerprint() }, 350)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try {
            cancellationSignal?.cancel()
        } catch (_: Exception) {
        }
        if (isFinishing) LockSession.lockScreenShowing = false
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // القفل ما يتخطاش بزر الرجوع — يروح لشاشة الموبايل الرئيسية
        moveTaskToBack(true)
    }

    private fun buildLayout(): View {
        val p = Ui.p
        val column = Ui.column(this, paddingDp = 24)
        column.gravity = Gravity.CENTER_HORIZONTAL

        val logo = Ui.logoTile(this, 84)
        val logoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER
        }
        logoRow.addView(logo)
        column.addView(logoRow, Ui.matchWrap(topMarginDp = 36, context = this))
        column.addView(
            Ui.text(this, "Hero دفتر مقفول", 28f, bold = true, color = p.primary,
                gravity = Gravity.CENTER),
            Ui.matchWrap(topMarginDp = 18, context = this)
        )
        column.addView(
            Ui.text(
                this, "اكتب الرقم السري أو استخدم بصمتك", 17f,
                color = p.onSurfaceVariant, gravity = Gravity.CENTER
            ),
            Ui.matchWrap(topMarginDp = 6, context = this)
        )

        dotsText = Ui.text(this, "", 40f, bold = true, color = p.gold,
            gravity = Gravity.CENTER)
        column.addView(dotsText, Ui.matchWrap(topMarginDp = 22, context = this))

        statusText = Ui.text(this, "", 17f, bold = true, color = p.error,
            gravity = Gravity.CENTER)
        column.addView(statusText, Ui.matchWrap(topMarginDp = 8, context = this))

        // لوحة أرقام كبيرة
        val keys = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("مسح", "0", "⌫")
        )
        for (rowKeys in keys) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            for (key in rowKeys) {
                val button = Button(this).apply {
                    text = key
                    textSize = if (key == "مسح") 18f else 28f
                    isAllCaps = false
                    stateListAnimator = null
                    minHeight = Ui.dp(context, 76)
                    setTextColor(p.onSurface)
                    background = Ui.rippleBg(context, p.surfaceContainerLow, 24, p.primary, p.cardBorder)
                    contentDescription = when (key) {
                        "⌫" -> "حذف رقم"
                        "مسح" -> "مسح الكل"
                        else -> "رقم $key"
                    }
                    setOnClickListener { onKey(key) }
                    Vibe.pressable(this)
                }
                row.addView(button, Ui.weightWrap(1f).apply {
                    marginEnd = Ui.dp(this@LockActivity, 10)
                })
            }
            column.addView(row, Ui.matchWrap(topMarginDp = 10, context = this))
        }

        fingerprintButton = Ui.tonalButton(this, "👆 افتح بالبصمة", 20f).apply {
            minHeight = Ui.dp(context, 68)
            visibility = if (AppLockSettings.fingerprintEnabled(this@LockActivity) &&
                biometricAvailable()
            ) View.VISIBLE else View.GONE
            setOnClickListener { promptFingerprint() }
        }
        column.addView(fingerprintButton, Ui.matchWrap(topMarginDp = 18, context = this))

        column.addView(
            Ui.text(
                this,
                "نسيت الرقم السري؟ مفيش طريقة استرجاع — الحل مسح بيانات التطبيق " +
                    "من إعدادات الموبايل، وده بيمسح العمليات اللي ما اتعملش لها نسخة احتياطية.",
                14f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
            ),
            Ui.matchWrap(topMarginDp = 20, context = this)
        )
        return Ui.wrapRoot(this, Ui.scrollColumn(this, column))
    }

    private fun updateDots() {
        val filled = "●".repeat(entered.length)
        val empty = "○".repeat((6 - entered.length).coerceAtLeast(0))
        dotsText.text = (filled + empty).toCharArray().joinToString(" ")
    }

    private fun updateLockoutStatus() {
        val remaining = AppLockSettings.lockoutRemainingMs(this)
        if (remaining > 0) {
            val seconds = (remaining + 999) / 1000
            statusText.text = "محاولات غلط كتير — استنى $seconds ثانية وحاول تاني"
            handler.postDelayed({ updateLockoutStatus() }, 1000)
        } else if (statusText.text.toString().startsWith("محاولات غلط كتير")) {
            statusText.text = ""
        }
    }

    private fun onKey(key: String) {
        when (key) {
            "⌫" -> if (entered.isNotEmpty()) entered.deleteCharAt(entered.length - 1)
            "مسح" -> entered.setLength(0)
            else -> {
                if (entered.length >= 6) return
                entered.append(key)
            }
        }
        updateDots()
        // تحقق تلقائي لما الرقم يكتمل (٤-٦ أرقام): جرّب عند كل طول صالح
        if (entered.length in 4..6) {
            val candidate = entered.toString()
            if (AppLockSettings.verifyPin(this, candidate)) {
                unlockAndFinish()
                return
            }
            if (entered.length == 6) {
                registerFailure()
            }
        }
    }

    private fun registerFailure() {
        val remainingBefore = AppLockSettings.lockoutRemainingMs(this)
        if (remainingBefore > 0) {
            updateLockoutStatus()
            entered.setLength(0)
            updateDots()
            return
        }
        val failures = AppLockSettings.recordFailure(this)
        Vibe.error(this)
        // اهتزاز الشاشة
        dotsText.animate().translationX(18f).setDuration(60)
            .withEndAction {
                dotsText.animate().translationX(-18f).setDuration(60)
                    .withEndAction {
                        dotsText.animate().translationX(0f).setDuration(60).start()
                    }.start()
            }.start()
        entered.setLength(0)
        updateDots()
        val delay = AttemptPolicy.delayMs(failures)
        statusText.text = if (delay > 0) {
            "الرقم غلط ($failures محاولات) — الانتظار ${delay / 1000} ثانية"
        } else {
            "الرقم السري غلط — حاول تاني"
        }
        updateLockoutStatus()
    }

    // ---------- البصمة ----------

    fun biometricAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        // BiometricManager من أندرويد 10 وcanAuthenticate(int) من 11؛
        // على 9 نكتفي بوجود حساس بصمة والطلب نفسه هيبلّغ لو مش متسجلة
        if (Build.VERSION.SDK_INT < 30) {
            return packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_FINGERPRINT
            )
        }
        return try {
            val manager = getSystemService(BiometricManager::class.java)
            manager?.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG
            ) == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    private fun promptFingerprint() {
        if (Build.VERSION.SDK_INT < 28 || biometricPromptShowing) return
        if (!biometricAvailable()) {
            statusText.text = "البصمة مش متاحة على الموبايل — اكتب الرقم السري"
            statusText.setTextColor(Ui.p.onSurfaceVariant)
            return
        }
        biometricPromptShowing = true
        cancellationSignal = CancellationSignal()
        val prompt = BiometricPrompt.Builder(this)
            .setTitle("افتح Hero دفتر")
            .setSubtitle("حط صباعك على حساس البصمة")
            .setNegativeButton(
                "استخدم الرقم السري", mainExecutor
            ) { _, _ -> biometricPromptShowing = false }
            .build()
        prompt.authenticate(
            cancellationSignal!!,
            Executors.newSingleThreadExecutor(),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult?
                ) {
                    biometricPromptShowing = false
                    runOnUiThread { unlockAndFinish() }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    biometricPromptShowing = false
                    runOnUiThread {
                        if (errorCode != 10 && errorCode != 13 && errorCode != 5
                        ) {
                            statusText.text =
                                "البصمة ما نفعش (${errString ?: "خطأ"}) — اكتب الرقم السري"
                            statusText.setTextColor(Ui.p.onSurfaceVariant)
                        }
                    }
                }

                override fun onAuthenticationFailed() {
                    runOnUiThread {
                        statusText.text = "البصمة مش متعرفة — جرّب تاني أو اكتب الرقم"
                        statusText.setTextColor(Ui.p.onSurfaceVariant)
                        Vibe.error(this@LockActivity)
                    }
                }
            }
        )
    }

    private fun unlockAndFinish() {
        AppLockSettings.clearFailures(this)
        LockSession.markUnlocked()
        LockSession.lockScreenShowing = false
        Vibe.success(this)
        finish()
        Ui.screenTransition(this)
    }
}
