package com.hero.ledger

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * قفل التطبيق الاختياري: PIN + بصمة.
 * الـ PIN لا يُحفظ أبداً كنص — ملح عشوائي + PBKDF2 فقط، ومش بيخرج
 * في النسخة الاحتياطية. مفيش باب خلفي: نسيان الـ PIN يعني مسح بيانات
 * التطبيق (تحذير صريح عند الإعداد).
 */
object PinHasher {

    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in 4..6 && pin.all { it.isDigit() }

    /** يرجع "saltBase64:hashBase64". */
    fun hash(pin: String, salt: ByteArray = randomSalt()): String {
        val derived = derive(pin, salt)
        return Base64Codec.encode(salt) + ":" + Base64Codec.encode(derived)
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split(":")
        if (parts.size != 2) return false
        return try {
            val salt = Base64Codec.decode(parts[0])
            val expected = Base64Codec.decode(parts[1])
            MessageDigest.isEqual(derive(pin, salt), expected)
        } catch (_: Exception) {
            false
        }
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
    }

    private fun randomSalt(): ByteArray =
        ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
}

/** تأخير متصاعد بعد محاولات غلط — منطق نقي. */
object AttemptPolicy {

    /** مدة الانتظار قبل المحاولة الجاية بالميللي ثانية. */
    fun delayMs(failedAttempts: Int): Long = when {
        failedAttempts < 5 -> 0L
        failedAttempts == 5 -> 30_000L
        failedAttempts == 6 -> 60_000L
        failedAttempts == 7 -> 120_000L
        failedAttempts == 8 -> 300_000L
        else -> 600_000L
    }

    fun remainingMs(failedAttempts: Int, lastFailureAt: Long, now: Long): Long {
        val delay = delayMs(failedAttempts)
        if (delay == 0L || lastFailureAt <= 0) return 0L
        return (lastFailureAt + delay - now).coerceAtLeast(0L)
    }
}

/** Base64 قياسي بسيط — متوافق مع الصيغة المحفوظة قبل كده، ويشتغل على أي أندرويد. */
object Base64Codec {
    private const val ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
            sb.append(ALPHABET[b0 shr 2])
            sb.append(ALPHABET[((b0 and 0x03) shl 4) or (b1 shr 4)])
            sb.append(
                if (i + 1 < data.size) ALPHABET[((b1 and 0x0F) shl 2) or (b2 shr 6)]
                else '='
            )
            sb.append(if (i + 2 < data.size) ALPHABET[b2 and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun decode(text: String): ByteArray {
        val clean = text.trim().trimEnd('=')
        val out = mutableListOf<Byte>()
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            val value = ALPHABET.indexOf(ch)
            require(value >= 0) { "base64 غير صالح" }
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.add((buffer shr bits).toByte())
            }
        }
        return out.toByteArray()
    }
}

/** قرار القفل عند الرجوع من الخلفية — منطق نقي. */
object LockPolicy {

    enum class Timeout(val label: String, val millis: Long) {
        IMMEDIATE("فوراً", 0L),
        ONE_MINUTE("بعد دقيقة", 60_000L),
        FIVE_MINUTES("بعد 5 دقائق", 300_000L)
    }

    /**
     * هل نقفل دلوقتي؟ [backgroundedAt] وقت ما التطبيق راح الخلفية
     * (0 = لسه ما راحش / أول تشغيل)، [unlockedThisSession] هل اتفتح
     * القفل في الجلسة دي أصلاً.
     */
    fun shouldLock(
        enabled: Boolean,
        unlockedThisSession: Boolean,
        backgroundedAt: Long,
        now: Long,
        timeout: Timeout
    ): Boolean {
        if (!enabled) return false
        if (!unlockedThisSession) return true // أول تشغيل
        if (backgroundedAt <= 0) return false
        return now - backgroundedAt >= timeout.millis
    }
}

object AppLockSettings {
    private const val PREFS = "hero_ledger_lock"
    private const val KEY_ENABLED = "lock_enabled"
    private const val KEY_PIN_HASH = "pin_hash"
    private const val KEY_FINGERPRINT = "fingerprint_enabled"
    private const val KEY_TIMEOUT = "timeout_name"
    private const val KEY_FAILURES = "failed_attempts"
    private const val KEY_LAST_FAILURE = "last_failure_at"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false) && hasPin(context)

    fun hasPin(context: Context): Boolean =
        !prefs(context).getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun setPin(context: Context, pin: String) {
        prefs(context).edit()
            .putString(KEY_PIN_HASH, PinHasher.hash(pin))
            .putBoolean(KEY_ENABLED, true)
            .putInt(KEY_FAILURES, 0)
            .apply()
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val stored = prefs(context).getString(KEY_PIN_HASH, null) ?: return false
        return PinHasher.verify(pin, stored)
    }

    fun disable(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, false)
            .remove(KEY_PIN_HASH)
            .putInt(KEY_FAILURES, 0)
            .apply()
    }

    fun fingerprintEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_FINGERPRINT, true)

    fun setFingerprintEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_FINGERPRINT, on).apply()
    }

    fun timeout(context: Context): LockPolicy.Timeout =
        try {
            LockPolicy.Timeout.valueOf(
                prefs(context).getString(KEY_TIMEOUT, LockPolicy.Timeout.IMMEDIATE.name)
                    ?: LockPolicy.Timeout.IMMEDIATE.name
            )
        } catch (_: Exception) {
            LockPolicy.Timeout.IMMEDIATE
        }

    fun setTimeout(context: Context, timeout: LockPolicy.Timeout) {
        prefs(context).edit().putString(KEY_TIMEOUT, timeout.name).apply()
    }

    fun failedAttempts(context: Context): Int = prefs(context).getInt(KEY_FAILURES, 0)

    fun recordFailure(context: Context, now: Long = System.currentTimeMillis()): Int {
        val count = failedAttempts(context) + 1
        prefs(context).edit()
            .putInt(KEY_FAILURES, count)
            .putLong(KEY_LAST_FAILURE, now)
            .apply()
        return count
    }

    fun clearFailures(context: Context) {
        prefs(context).edit().putInt(KEY_FAILURES, 0).apply()
    }

    fun lockoutRemainingMs(
        context: Context, now: Long = System.currentTimeMillis()
    ): Long = AttemptPolicy.remainingMs(
        failedAttempts(context),
        prefs(context).getLong(KEY_LAST_FAILURE, 0L),
        now
    )
}

/** حالة جلسة القفل في الذاكرة فقط. */
object LockSession {
    @Volatile
    var unlockedThisSession: Boolean = false
    @Volatile
    var backgroundedAt: Long = 0L
    @Volatile
    var lockScreenShowing: Boolean = false

    fun markUnlocked() {
        unlockedThisSession = true
        backgroundedAt = 0L
    }
}

/**
 * تتبّع الخلفية/المقدمة على مستوى التطبيق: القفل عند التشغيل والرجوع
 * بعد المهلة المختارة. الإرسال التلقائي وحفظ التنزيلات بيشتغلوا في
 * الخلفية عادي من غير فتح قفل (خدمات/منبّهات، مش شاشات).
 */
class LedgerApp : Application() {

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                startedActivities++
            }

            override fun onActivityResumed(activity: Activity) {
                maybeLock(activity)
            }

            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                startedActivities--
                if (startedActivities <= 0) {
                    startedActivities = 0
                    LockSession.backgroundedAt = System.currentTimeMillis()
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun maybeLock(activity: Activity) {
        if (activity is LockActivity) return
        if (LockSession.lockScreenShowing) return
        val should = LockPolicy.shouldLock(
            enabled = AppLockSettings.enabled(this),
            unlockedThisSession = LockSession.unlockedThisSession,
            backgroundedAt = LockSession.backgroundedAt,
            now = System.currentTimeMillis(),
            timeout = AppLockSettings.timeout(this)
        )
        if (should) {
            LockSession.lockScreenShowing = true
            activity.startActivity(
                android.content.Intent(activity, LockActivity::class.java)
            )
        }
    }
}
