package com.hero.ledger

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** تشفير AES-GCM نقي — قابل للاختبار على JVM بمفتاح مُمرَّر. */
object CryptoBox {
    private const val IV_LENGTH = 12
    private const val TAG_BITS = 128

    /** يرجّع IV + النص المشفّر ملزوقين. */
    fun encrypt(key: SecretKey, plaintext: ByteArray): ByteArray {
        val iv = ByteArray(IV_LENGTH).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return iv + cipher.doFinal(plaintext)
    }

    fun decrypt(key: SecretKey, data: ByteArray): ByteArray {
        require(data.size > IV_LENGTH) { "بيانات مشفّرة ناقصة" }
        val iv = data.copyOfRange(0, IV_LENGTH)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(data.copyOfRange(IV_LENGTH, data.size))
    }
}

/**
 * إعدادات الإرسال التلقائي بتيليجرام.
 * التوكن سر: يدخل في التطبيق فقط، ويُحفظ مشفّراً بمفتاح AndroidKeyStore،
 * ولا يخرج في النسخة الاحتياطية ولا يظهر كاملاً في الواجهة أبداً.
 */
object TelegramSettings {
    private const val PREFS = "hero_ledger"
    private const val KEY_ALIAS = "hero_ledger_telegram_token"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun keyStoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun saveToken(context: Context, token: String) {
        val encrypted = CryptoBox.encrypt(keyStoreKey(), token.trim().toByteArray(Charsets.UTF_8))
        prefs(context).edit()
            .putString("tg_token_enc", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun token(context: Context): String? {
        val stored = prefs(context).getString("tg_token_enc", null) ?: return null
        return try {
            String(
                CryptoBox.decrypt(keyStoreKey(), Base64.decode(stored, Base64.NO_WRAP)),
                Charsets.UTF_8
            )
        } catch (_: Exception) {
            null
        }
    }

    fun hasToken(context: Context): Boolean =
        !prefs(context).getString("tg_token_enc", null).isNullOrBlank()

    /** شكل مقنّع للعرض — لا يُظهر أي جزء من التوكن. */
    fun maskedToken(context: Context): String =
        if (hasToken(context)) "•••••••••••• (محفوظ ومشفّر)" else "لسه ما اتحطش"

    fun clearToken(context: Context) {
        prefs(context).edit().remove("tg_token_enc").remove("tg_bot_username").apply()
    }

    fun botUsername(context: Context): String? =
        prefs(context).getString("tg_bot_username", null)

    fun saveBotUsername(context: Context, username: String) {
        prefs(context).edit().putString("tg_bot_username", username).apply()
    }

    fun chatId(context: Context): Long = prefs(context).getLong("tg_chat_id", 0L)
    fun chatName(context: Context): String = prefs(context).getString("tg_chat_name", "") ?: ""

    fun saveChat(context: Context, chatId: Long, chatName: String) {
        prefs(context).edit()
            .putLong("tg_chat_id", chatId)
            .putString("tg_chat_name", chatName)
            .apply()
    }

    fun enabled(context: Context): Boolean =
        prefs(context).getBoolean("tg_enabled", false)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("tg_enabled", on).apply()
    }

    fun sendHour(context: Context): Int = prefs(context).getInt("tg_hour", 21)
    fun sendMinute(context: Context): Int = prefs(context).getInt("tg_minute", 0)

    fun saveSendTime(context: Context, hour: Int, minute: Int) {
        prefs(context).edit().putInt("tg_hour", hour).putInt("tg_minute", minute).apply()
    }

    fun monthlyEnabled(context: Context): Boolean =
        prefs(context).getBoolean("tg_monthly", false)

    fun setMonthlyEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("tg_monthly", on).apply()
    }

    /**
     * إرسال كشف الأسبوع آخر يوم في الأسبوع. مفعّل افتراضياً عشان الحساب
     * الأسبوعي يوصل لوحده لو تيليجرام متظبط أصلاً — ويتقفّل من الإعدادات.
     */
    fun weeklyEnabled(context: Context): Boolean =
        prefs(context).getBoolean("tg_weekly", true)

    fun setWeeklyEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("tg_weekly", on).apply()
    }

    /** يوم فاضي: true = تخطي بصمت (الافتراضي)، false = إرسال «لا مصاريف اليوم». */
    fun skipEmptyDay(context: Context): Boolean =
        prefs(context).getBoolean("tg_skip_empty", true)

    fun setSkipEmptyDay(context: Context, skip: Boolean) {
        prefs(context).edit().putBoolean("tg_skip_empty", skip).apply()
    }

    /** إعادة إرسال الكشف المعدّل لو اتسجل يوم فات كشفه اتبعت (0.1.11). مفعّلة افتراضياً. */
    fun amendedEnabled(context: Context): Boolean =
        prefs(context).getBoolean("tg_amended", true)

    fun setAmendedEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("tg_amended", on).apply()
    }

    // سجل الإرسال لمنع التكرار + سجل كل الفترات المبعوتة فعلاً (للكشف المعدّل)
    fun lastSentDay(context: Context): String =
        prefs(context).getString("tg_last_sent_day", "") ?: ""

    fun markDaySent(context: Context, dayKey: String, actuallySent: Boolean = true) {
        val editor = prefs(context).edit().putString("tg_last_sent_day", dayKey)
        if (actuallySent && dayKey.isNotBlank()) {
            editor.putStringSet("tg_sent_days", sentDays(context) + dayKey)
        }
        editor.apply()
    }

    fun lastSentMonth(context: Context): String =
        prefs(context).getString("tg_last_sent_month", "") ?: ""

    fun markMonthSent(context: Context, monthKey: String, actuallySent: Boolean = true) {
        val editor = prefs(context).edit().putString("tg_last_sent_month", monthKey)
        if (actuallySent && monthKey.isNotBlank()) {
            editor.putStringSet("tg_sent_months", sentMonths(context) + monthKey)
        }
        editor.apply()
    }

    fun lastSentWeek(context: Context): String =
        prefs(context).getString("tg_last_sent_week", "") ?: ""

    fun markWeekSent(context: Context, weekKey: String, actuallySent: Boolean = true) {
        val editor = prefs(context).edit().putString("tg_last_sent_week", weekKey)
        if (actuallySent && weekKey.isNotBlank()) {
            editor.putStringSet("tg_sent_weeks", sentWeeks(context) + weekKey)
        }
        editor.apply()
    }

    /** الفترات اللي كشفها اتبعت فعلاً. آخر فترة قديمة بتتزرع من سجل ما قبل 0.1.11. */
    fun sentDays(context: Context): Set<String> =
        (prefs(context).getStringSet("tg_sent_days", null) ?: emptySet()) +
            listOf(lastSentDay(context)).filter { it.isNotBlank() }

    fun sentWeeks(context: Context): Set<String> =
        (prefs(context).getStringSet("tg_sent_weeks", null) ?: emptySet()) +
            listOf(lastSentWeek(context)).filter { it.isNotBlank() }

    fun sentMonths(context: Context): Set<String> =
        (prefs(context).getStringSet("tg_sent_months", null) ?: emptySet()) +
            listOf(lastSentMonth(context)).filter { it.isNotBlank() }

    // طابور الكشوف المعدّلة: مفتاح فترة ← وقت الاستحقاق (بعد فترة تجميع قصيرة)
    fun pendingAmended(context: Context): Map<String, Long> =
        AmendedLogic.decodePending(prefs(context).getString("tg_pending_amended", "") ?: "")

    fun savePendingAmended(context: Context, pending: Map<String, Long>) {
        prefs(context).edit()
            .putString("tg_pending_amended", AmendedLogic.encodePending(pending))
            .apply()
    }

    fun lastStatus(context: Context): String =
        prefs(context).getString("tg_last_status", "") ?: ""

    fun saveStatus(context: Context, status: String) {
        prefs(context).edit().putString("tg_last_status", status).apply()
    }

    fun retryCount(context: Context): Int = prefs(context).getInt("tg_retry_count", 0)

    fun saveRetryCount(context: Context, count: Int) {
        prefs(context).edit().putInt("tg_retry_count", count).apply()
    }

    fun isConfigured(context: Context): Boolean =
        hasToken(context) && chatId(context) != 0L
}

/** محادثة ظهرت في getUpdates. */
data class TelegramChat(val id: Long, val displayName: String, val type: String)

class TelegramException(message: String) : Exception(message)

/**
 * عميل Bot API بسيط بـ HttpsURLConnection — بدون مكتبات خارجية.
 * كل الأخطاء تتحول لرسائل عربية واضحة.
 */
object TelegramApi {

    private fun apiUrl(token: String, method: String) =
        "https://api.telegram.org/bot$token/$method"

    private fun readResponse(conn: HttpURLConnection): JSONObject {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
        val json = try {
            JSONObject(body)
        } catch (_: Exception) {
            throw TelegramException("رد غير مفهوم من تيليجرام (كود $code)")
        }
        if (!json.optBoolean("ok", false)) {
            val description = json.optString("description", "")
            throw TelegramException(arabicError(code, description))
        }
        return json
    }

    fun arabicError(code: Int, description: String): String = when {
        code == 401 || description.contains("Unauthorized", true) ->
            "التوكن غلط أو اتلغى. اتأكد إنك نسخته كامل من BotFather."
        description.contains("chat not found", true) ->
            "المحادثة مش موجودة. لازم المدير يفتح البوت ويدوس Start الأول."
        description.contains("bot was blocked", true) ->
            "المدير حظر البوت. لازم يفك الحظر ويدوس Start تاني."
        description.contains("not enough rights", true) ->
            "البوت مالوش صلاحية يبعت في المحادثة دي."
        code == 429 -> "تيليجرام بيطلب نهدّي الإرسال شوية. هنحاول تاني لوحدنا."
        code >= 500 -> "خدمة تيليجرام فيها مشكلة مؤقتة. هنحاول تاني لوحدنا."
        else -> "تيليجرام رفض الطلب (كود $code): $description"
    }

    private fun postJson(token: String, method: String, payload: JSONObject): JSONObject {
        val conn = (URL(apiUrl(token, method)).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
            }
            return readResponse(conn)
        } catch (e: TelegramException) {
            throw e
        } catch (e: Exception) {
            throw TelegramException(networkError(e))
        } finally {
            conn.disconnect()
        }
    }

    private fun get(token: String, method: String, query: String = ""): JSONObject {
        val conn = (URL(apiUrl(token, method) + query).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 30_000
        }
        try {
            return readResponse(conn)
        } catch (e: TelegramException) {
            throw e
        } catch (e: Exception) {
            throw TelegramException(networkError(e))
        } finally {
            conn.disconnect()
        }
    }

    private fun networkError(e: Exception): String =
        "مش قادر أوصل لتيليجرام. اتأكد إن فيه إنترنت شغال على الموبايل. (${e.javaClass.simpleName})"

    /** اسم البوت — للتأكد من التوكن وعرض رابط البوت للمدير. */
    fun getMe(token: String): String {
        val result = get(token, "getMe").optJSONObject("result")
            ?: throw TelegramException("رد غير مفهوم من تيليجرام")
        return result.optString("username", "")
    }

    /** أحدث المحادثات اللي كلمت البوت — عشان نختار محادثة المدير. */
    fun discoverChats(token: String): List<TelegramChat> {
        val updates = get(token, "getUpdates", "?limit=50&timeout=0")
            .optJSONArray("result") ?: return emptyList()
        val chats = LinkedHashMap<Long, TelegramChat>()
        for (i in 0 until updates.length()) {
            val update = updates.optJSONObject(i) ?: continue
            val message = update.optJSONObject("message")
                ?: update.optJSONObject("channel_post")
                ?: update.optJSONObject("my_chat_member")
                ?: continue
            val chat = message.optJSONObject("chat") ?: continue
            val id = chat.optLong("id", 0L)
            if (id == 0L) continue
            val name = listOf(
                chat.optString("title"),
                listOf(chat.optString("first_name"), chat.optString("last_name"))
                    .filter { it.isNotBlank() }.joinToString(" "),
                chat.optString("username").let { if (it.isBlank()) "" else "@$it" }
            ).firstOrNull { it.isNotBlank() } ?: "محادثة $id"
            // الأحدث يطغى: نحذف ونعيد الإضافة عشان الترتيب يبقى الأحدث آخراً
            chats.remove(id)
            chats[id] = TelegramChat(id, name, chat.optString("type", ""))
        }
        return chats.values.toList().reversed()
    }

    fun sendMessage(token: String, chatId: Long, text: String) {
        // حد تيليجرام 4096 حرف للرسالة — نقسم عند الحاجة
        for (chunk in splitMessage(text)) {
            postJson(
                token, "sendMessage",
                JSONObject().put("chat_id", chatId).put("text", chunk)
            )
        }
    }

    fun splitMessage(text: String, limit: Int = 4000): List<String> {
        if (text.length <= limit) return listOf(text)
        val chunks = mutableListOf<String>()
        var current = StringBuilder()
        for (line in text.lines()) {
            if (current.length + line.length + 1 > limit && current.isNotEmpty()) {
                chunks.add(current.toString().trimEnd())
                current = StringBuilder()
            }
            current.appendLine(line)
        }
        if (current.isNotBlank()) chunks.add(current.toString().trimEnd())
        return chunks.ifEmpty { listOf(text.take(limit)) }
    }

    /** إرسال ملف Word كمستند multipart. */
    fun sendDocument(
        token: String, chatId: Long, fileName: String,
        bytes: ByteArray, caption: String
    ) {
        val boundary = "HeroLedger" + System.currentTimeMillis()
        val conn = (URL(apiUrl(token, "sendDocument")).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        try {
            conn.outputStream.use { out ->
                fun field(name: String, value: String) {
                    out.write("--$boundary\r\n".toByteArray())
                    out.write(
                        "Content-Disposition: form-data; name=\"$name\"\r\n\r\n"
                            .toByteArray()
                    )
                    out.write(value.toByteArray(Charsets.UTF_8))
                    out.write("\r\n".toByteArray())
                }
                field("chat_id", chatId.toString())
                if (caption.isNotBlank()) field("caption", caption.take(1024))
                out.write("--$boundary\r\n".toByteArray())
                val safeName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
                out.write(
                    ("Content-Disposition: form-data; name=\"document\"; " +
                        "filename*=UTF-8''$safeName\r\n").toByteArray()
                )
                out.write(
                    ("Content-Type: application/vnd.openxmlformats-officedocument." +
                        "wordprocessingml.document\r\n\r\n").toByteArray()
                )
                out.write(bytes)
                out.write("\r\n--$boundary--\r\n".toByteArray())
            }
            readResponse(conn)
        } catch (e: TelegramException) {
            throw e
        } catch (e: Exception) {
            throw TelegramException(networkError(e))
        } finally {
            conn.disconnect()
        }
    }
}
