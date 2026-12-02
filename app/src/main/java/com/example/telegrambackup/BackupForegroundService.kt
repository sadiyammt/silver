package com.example.telegrambackup

import android.app.*
import android.content.pm.ServiceInfo
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.concurrent.Executors

/**
 * এই সার্ভিসটা ব্যাকগ্রাউন্ডে সবসময় চলে এবং MediaStore-এ নতুন কোনো ফাইল
 * (ছবি, ভিডিও, অডিও ইত্যাদি) যোগ হলেই সেটা ডিটেক্ট করে Telegram-এ পাঠায়।
 *
 * নেট না থাকলে বা ইউজার গ্যালারি থেকে মূল ফাইলটা দ্রুত ডিলিট করে দিলেও ব্যাকআপ যাতে
 * মিস না হয়, তাই ফাইল পাওয়ামাত্র সেটার একটা কপি অ্যাপের নিজস্ব হিডেন স্টোরেজে
 * (filesDir/backup_pending — গ্যালারি বা অন্য কোনো অ্যাপে দেখা যায় না) রাখা হয়।
 * সব বটে সফলভাবে আপলোড শেষ না হওয়া পর্যন্ত এই হিডেন কপিটা মোছা হয় না; আপলোড শেষ
 * হলেই সাথে সাথে মুছে ফেলা হয়, যাতে অতিরিক্ত স্টোরেজ দখল না করে।
 */
class BackupForegroundService : Service() {

    private lateinit var prefs: PrefsManager
    private lateinit var observer: ContentObserver
    private val workExecutor = Executors.newSingleThreadExecutor()

    // কোন ফাইল এখন প্রসেস হচ্ছে তা ট্র্যাক করে — একই ফাইল দুইবার একসাথে আপলোড হওয়া আটকাতে
    private val inProgressIds = Collections.synchronizedSet(mutableSetOf<Long>())

    // হিডেন কপি রাখার ফোল্ডার — শুধু অ্যাপের নিজের, গ্যালারি/অন্য অ্যাপ এখানে অ্যাক্সেস পায় না
    private val pendingDir: File by lazy {
        File(filesDir, "backup_pending").apply { mkdirs() }
    }

    companion object {
        const val CHANNEL_ID = "backup_channel"
        const val NOTIF_ID = 1001
        // কোন এক্সটেনশন ব্যাকআপ হবে তার তালিকা MediaExtensions.kt-তে রাখা আছে
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        prefs.lastHeartbeat = System.currentTimeMillis()
        startForeground(NOTIF_ID, buildNotification("Backup service is running"))

        // নতুন ফাইল এলে Android এই observer-কে নোটিফাই করবে
        observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                super.onChange(selfChange, uri)
                workExecutor.execute { runBackupCycle() }
            }
        }

        // সব ধরনের ফাইল কভার করতে external files URI তে observer বসানো হলো
        contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri("external"),
            true,
            observer
        )

        // সার্ভিস চালু হওয়ার সাথে সাথে একবার পুরনো/মিস হওয়া ও পেন্ডিং ফাইল চেক করে নেওয়া হলো
        workExecutor.execute { runBackupCycle() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // সিস্টেম মেমোরির চাপে সার্ভিস কিল করলে, এটা শেষবার দেওয়া ইন্টেন্ট সহ আবার চালু হবে
        return START_REDELIVER_INTENT
    }

    override fun onDestroy() {
        super.onDestroy()
        contentResolver.unregisterContentObserver(observer)
        workExecutor.shutdown()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun runBackupCycle() {
        // সার্ভিস যে এখনো বেঁচে আছে ও কাজ করছে, তার প্রমাণ হিসেবে সময় লিখে রাখা হলো।
        prefs.lastHeartbeat = System.currentTimeMillis()

        // পুরো সাইকেলটা try-catch এ মোড়ানো হলো, যাতে কোনো একটা ফাইলে সমস্যা হলেও
        // পুরো সার্ভিস ক্র্যাশ করে বন্ধ হয়ে না যায়
        try {
            if (!prefs.isConfigured()) return
            val destinations = buildDestinations()

            // ১) আগে যেসব ফাইলের হিডেন কপি জমা আছে কিন্তু সব বটে এখনো পাঠানো শেষ হয়নি,
            //    সেগুলো আগে চেষ্টা করা হচ্ছে (নেট ফিরে এলে বা আগের চেষ্টা ব্যর্থ হলে এখানে ধরা পড়ে)
            flushPendingEntries(destinations)

            // ২) এরপর MediaStore স্ক্যান করে একদম নতুন ফাইল খোঁজা হচ্ছে
            scanForBrandNewFiles(destinations)
        } catch (e: Exception) {
            updateNotification("Backup running (recovered from an error)")
        }
    }

    private fun buildDestinations(): List<Pair<Int, TelegramUploader>> {
        // প্রধান বট সবসময় থাকবে (channelIndex 1); দ্বিতীয় বট সেট করা থাকলে সেটাও যোগ হবে (channelIndex 2)
        val destinations = mutableListOf(1 to TelegramUploader(prefs.botToken, prefs.chatId))
        if (prefs.isSecondBotConfigured()) {
            destinations.add(2 to TelegramUploader(prefs.botToken2, prefs.chatId2))
        }
        return destinations
    }

    /** আগে কপি করা কিন্তু এখনো সব বটে পাঠানো শেষ হয়নি এমন ফাইলগুলো আবার চেষ্টা করে */
    private fun flushPendingEntries(destinations: List<Pair<Int, TelegramUploader>>) {
        for (entry in prefs.getPendingEntries()) {
            if (!inProgressIds.add(entry.mediaId)) continue
            try {
                val file = File(entry.cachedPath)
                if (!file.exists()) {
                    // হিডেন কপিটাই কোনোভাবে হারিয়ে গেলে (যেমন ইউজার ম্যানুয়ালি অ্যাপ ডেটা ক্লিয়ার করলে)
                    // বারবার চেষ্টা এড়াতে এন্ট্রিটা সরিয়ে ফেলা হলো
                    prefs.removePendingEntry(entry.mediaId)
                    continue
                }
                uploadToRemainingDestinations(entry.mediaId, entry.displayName, file, destinations)
            } finally {
                inProgressIds.remove(entry.mediaId)
            }
        }
    }

    /** MediaStore স্ক্যান করে একদম নতুন ফাইল খুঁজে, হিডেন কপি রেখে আপলোডের চেষ্টা করে */
    private fun scanForBrandNewFiles(destinations: List<Pair<Int, TelegramUploader>>) {
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.MEDIA_TYPE
        )
        // SQL লেভেলে শুধু সাইজ ০ এর বেশি কিনা তা চেক করা হচ্ছে; আসল টাইপ-ফিল্টারিং
        // (ছবি/ভিডিও/অডিও হোয়াইটলিস্ট + ইউজারের স্কিপ-লিস্ট) নিচে কোডে extension দিয়ে হচ্ছে,
        // কারণ অনেক RAW/বিশেষায়িত এক্সটেনশন MediaStore-এর নিজস্ব TYPE কলাম চেনে না।
        val selection = "${MediaStore.Files.FileColumns.SIZE} > 0"

        val skipExtensions = prefs.getSkipExtensions()

        contentResolver.query(
            collection, projection, selection, null,
            "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol) ?: "file_$id"

                // ডিফল্ট হোয়াইটলিস্টে নেই এমন এক্সটেনশন (যেমন txt, pdf, apk) এমনিতেই বাদ
                if (!MediaExtensions.isBackupEligible(name)) continue
                // ইউজার নিজে "Skip this file types" এ যোগ করা এক্সটেনশন হলেও বাদ
                if (MediaExtensions.extensionOf(name) in skipExtensions) continue

                if (!inProgressIds.add(id)) continue // আগে থেকেই প্রসেস হচ্ছে — স্কিপ

                try {
                    val pendingDestinations = destinations.filter { (channelIndex, _) ->
                        !prefs.isAlreadyUploaded(id, channelIndex)
                    }
                    if (pendingDestinations.isEmpty()) continue // সবগুলোতেই আগে পাঠানো হয়ে গেছে

                    // ইতিমধ্যে হিডেন কপি থাকলে (আগের সাইকেলে কপি হয়েছিল) সেটাই ব্যবহার করা হচ্ছে,
                    // না থাকলে এখনই মূল ফাইল থেকে হিডেন স্টোরেজে কপি করা হচ্ছে
                    val existing = prefs.getPendingEntries().firstOrNull { it.mediaId == id }
                    val localCopy = if (existing != null && File(existing.cachedPath).exists()) {
                        File(existing.cachedPath)
                    } else {
                        val fileUri = Uri.withAppendedPath(collection, id.toString())
                        val copied = copyToHiddenStorage(fileUri, id, name) ?: continue
                        // কপি হওয়ামাত্র এন্ট্রি সেভ — মূল ফাইল এখন ডিলিট হয়ে গেলেও এই কপিটা টিকে থাকবে
                        prefs.addPendingEntry(id, name, copied.absolutePath)
                        copied
                    }

                    uploadToRemainingDestinations(id, name, localCopy, destinations)
                } finally {
                    inProgressIds.remove(id)
                }
            }
        }
    }

    /** যেসব ডেস্টিনেশনে এখনো পাঠানো হয়নি সেগুলোতে পাঠায়; সব শেষ হলে হিডেন কপি মুছে ফেলে */
    private fun uploadToRemainingDestinations(
        id: Long,
        name: String,
        localCopy: File,
        destinations: List<Pair<Int, TelegramUploader>>
    ) {
        val pendingDestinations = destinations.filter { (channelIndex, _) ->
            !prefs.isAlreadyUploaded(id, channelIndex)
        }

        for ((channelIndex, uploader) in pendingDestinations) {
            val success = uploader.uploadFile(localCopy, name)
            if (success) {
                prefs.markUploaded(id, channelIndex)
                prefs.incrementUploadedCount()
                updateNotification("মোট ব্যাকআপ: ${prefs.totalUploadedCount} • সর্বশেষ: $name")
            }
            // ব্যর্থ হলে মার্ক করা হচ্ছে না — নেট ফিরলে পরের সাইকেলে এই বটেই আবার চেষ্টা হবে,
            // আর ততক্ষণ হিডেন কপিটা থেকেই যাবে
        }

        // শুধু তখনই হিডেন কপি মোছা হচ্ছে যখন সবগুলো বটে পাঠানো সত্যিই শেষ হয়ে গেছে
        val allDone = destinations.all { (channelIndex, _) -> prefs.isAlreadyUploaded(id, channelIndex) }
        if (allDone) {
            localCopy.delete()
            prefs.removePendingEntry(id)
        }
    }

    /** কনটেন্ট URI থেকে ফাইলটা অ্যাপের হিডেন (filesDir) স্টোরেজে কপি করে — গ্যালারিতে দেখা যায় না */
    private fun copyToHiddenStorage(uri: Uri, mediaId: Long, displayName: String): File? {
        return try {
            // একই নামের একাধিক ফাইল হতে পারে, তাই mediaId দিয়ে প্রিফিক্স করা হলো যাতে একটা অন্যটাকে ওভাররাইট না করে
            val outFile = File(pendingDir, "${mediaId}_$displayName")
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            outFile
        } catch (e: Exception) {
            null
        }
    }

    private fun buildNotification(text: String): Notification {
        val channel = NotificationChannel(
            CHANNEL_ID, "Backup Service", NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Syncro")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val notification = buildNotification(text)
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification)
    }
}
