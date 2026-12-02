package com.example.telegrambackup

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

/**
 * সব সেটিংস ও "কোন ফাইল আগেই আপলোড হয়েছে" তার লগ এখানে রাখা হয়,
 * যাতে ফোন রিস্টার্ট হলেও ডুপ্লিকেট আপলোড না হয়।
 */
class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("telegram_backup_prefs", Context.MODE_PRIVATE)

    var botToken: String
        get() = prefs.getString("bot_token", "") ?: ""
        set(value) = prefs.edit().putString("bot_token", value).apply()

    var chatId: String
        get() = prefs.getString("chat_id", "") ?: ""
        set(value) = prefs.edit().putString("chat_id", value).apply()

    var isRunning: Boolean
        get() = prefs.getBoolean("is_running", false)
        set(value) = prefs.edit().putBoolean("is_running", value).apply()

    /** সার্ভিস সচল থাকলে প্রতি স্ক্যানে এই টাইমস্ট্যাম্প আপডেট হয়;
     * Watchdog Worker এটা দেখে বোঝে সার্ভিস সত্যিই চলছে, নাকি নিঃশব্দে বন্ধ হয়ে গেছে */
    var lastHeartbeat: Long
        get() = prefs.getLong("last_heartbeat", 0L)
        set(value) = prefs.edit().putLong("last_heartbeat", value).apply()

    // ---------- দ্বিতীয় বট (ঐচ্ছিক) ----------

    var botToken2: String
        get() = prefs.getString("bot_token_2", "") ?: ""
        set(value) = prefs.edit().putString("bot_token_2", value).apply()

    var chatId2: String
        get() = prefs.getString("chat_id_2", "") ?: ""
        set(value) = prefs.edit().putString("chat_id_2", value).apply()

    fun isSecondBotConfigured(): Boolean {
        if (botToken2.isBlank() || chatId2.isBlank()) return false
        // দ্বিতীয় বট যদি প্রথম বটের সাথে Token+Chat ID তে হুবহু মিলে যায়,
        // তাহলে সেটাকে আলাদা ডেস্টিনেশন না ধরে বাদ দেওয়া হলো — ডুপ্লিকেট আপলোড বন্ধ করতে
        if (botToken2 == botToken && chatId2 == chatId) return false
        return true
    }

    // ---------- মোট আপলোড কাউন্টার ----------

    var totalUploadedCount: Int
        get() = prefs.getInt("total_uploaded_count", 0)
        set(value) = prefs.edit().putInt("total_uploaded_count", value).apply()

    fun incrementUploadedCount() {
        totalUploadedCount = totalUploadedCount + 1
    }

    // ---------- পিন লকআউট ----------

    var failedPinAttempts: Int
        get() = prefs.getInt("failed_pin_attempts", 0)
        set(value) = prefs.edit().putInt("failed_pin_attempts", value).apply()

    var pinLockedUntil: Long
        get() = prefs.getLong("pin_locked_until", 0L)
        set(value) = prefs.edit().putLong("pin_locked_until", value).apply()

    /**
     * প্রতিটা ডেস্টিনেশনের (বট) জন্য আলাদা আপলোড-লগ রাখা হয়, channelIndex দিয়ে।
     * channelIndex 1 = প্রধান বট, 2 = দ্বিতীয় বট। এতে একটা বটে পাঠানো সফল হলেও
     * অন্যটাতে ব্যর্থ হলে, পরের স্ক্যানে শুধু বাকি থাকা বটেই আবার চেষ্টা হবে।
     */
    fun isAlreadyUploaded(mediaId: Long, channelIndex: Int = 1): Boolean {
        return prefs.getStringSet("uploaded_ids_$channelIndex", emptySet())
            ?.contains(mediaId.toString()) ?: false
    }

    fun markUploaded(mediaId: Long, channelIndex: Int = 1) {
        val key = "uploaded_ids_$channelIndex"
        val current = prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(mediaId.toString())
        prefs.edit().putStringSet(key, current).apply()
    }

    fun isConfigured(): Boolean = botToken.isNotBlank() && chatId.isNotBlank()

    // ---------- ইউজারের নিজের বাদ দেওয়া এক্সটেনশন (Skip this file types) ----------
    // ডিফল্ট হোয়াইটলিস্টে (MediaExtensions) থাকলেও, ইউজার এখানে যোগ করা এক্সটেনশন বাদ যাবে

    var skipExtensionsCsv: String
        get() = prefs.getString("skip_extensions_csv", "") ?: ""
        set(value) = prefs.edit().putString("skip_extensions_csv", value).apply()

    fun getSkipExtensions(): Set<String> =
        skipExtensionsCsv.split(",")
            .map { it.trim().trimStart('.').lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

    // ---------- পেন্ডিং (এখনো সম্পূর্ণ আপলোড হয়নি এমন) ফাইলের হিডেন কপির তালিকা ----------
    // ফাইল তৈরি হওয়ামাত্র এর একটা কপি অ্যাপের নিজস্ব (গ্যালারিতে দেখা যায় না এমন) স্টোরেজে
    // রাখা হয় এবং এই তালিকায় যোগ হয়। নেট না থাকলে বা ইউজার মূল ফাইল ডিলিট করে দিলেও এই
    // কপিটা থেকে যায়, যতক্ষণ না সব বটে সফলভাবে আপলোড শেষ হয়।

    fun addPendingEntry(mediaId: Long, displayName: String, cachedPath: String) {
        val key = "pending_entries"
        val current = HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
        current.add("$mediaId::$displayName::$cachedPath")
        prefs.edit().putStringSet(key, current).apply()
    }

    fun removePendingEntry(mediaId: Long) {
        val key = "pending_entries"
        val current = HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
        current.removeAll { it.startsWith("$mediaId::") }
        prefs.edit().putStringSet(key, current).apply()
    }

    data class PendingEntry(val mediaId: Long, val displayName: String, val cachedPath: String)

    fun getPendingEntries(): List<PendingEntry> {
        val raw = prefs.getStringSet("pending_entries", emptySet()) ?: emptySet()
        return raw.mapNotNull { entry ->
            val parts = entry.split("::", limit = 3)
            if (parts.size == 3) {
                val id = parts[0].toLongOrNull() ?: return@mapNotNull null
                PendingEntry(id, parts[1], parts[2])
            } else null
        }
    }

    // ---------- অ্যাপ লক (PIN) ----------

    /** PIN কখনো প্লেইন টেক্সটে সেভ হয় না, শুধু তার হ্যাশ (SHA-256) সেভ থাকে */
    private fun hash(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun isPinSet(): Boolean = prefs.getString("pin_hash", null) != null

    fun setPin(pin: String) {
        prefs.edit().putString("pin_hash", hash(pin)).apply()
    }

    fun verifyPin(pin: String): Boolean {
        val saved = prefs.getString("pin_hash", null) ?: return false
        return saved == hash(pin)
    }

    fun clearPin() {
        prefs.edit().remove("pin_hash").apply()
    }
}
