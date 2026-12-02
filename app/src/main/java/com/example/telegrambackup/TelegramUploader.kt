package com.example.telegrambackup

import android.content.ContentResolver
import android.net.Uri
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Telegram Bot API-র sendDocument এন্ডপয়েন্ট ব্যবহার করে ফাইল পাঠায়।
 * sendDocument ব্যবহার করা হয়েছে (sendPhoto নয়) কারণ এতে ছবি/ভিডিও/যেকোনো
 * ফাইল অরিজিনাল কোয়ালিটিতে যায়, Telegram কম্প্রেস করে না।
 */
class TelegramUploader(private val botToken: String, private val chatId: String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * localFile: আপলোড করার জন্য ক্যাশে কপি করা আসল ফাইল
     * caption: ফাইলের নাম/পাথ ক্যাপশন হিসেবে দেখানো হবে, যাতে কোনটা কী বোঝা যায়
     *
     * রিটার্ন করে true যদি সফল হয়, false হলে কলিং কোড পরে আবার চেষ্টা করবে।
     */
    fun uploadFile(localFile: File, caption: String): Boolean {
        if (!localFile.exists() || localFile.length() == 0L) return false

        // টেলিগ্রামের বট API-তে ফাইল সর্বোচ্চ ৫০ MB পাঠানো যায়
        val maxSizeBytes = 50 * 1024 * 1024
        if (localFile.length() > maxSizeBytes) {
            return false
        }

        val mediaType = guessMediaType(localFile.name)

        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("chat_id", chatId)
            .addFormDataPart("caption", caption.take(1024))
            .addFormDataPart(
                "document",
                localFile.name,
                localFile.asRequestBody(mediaType)
            )
            .build()

        val request = Request.Builder()
            .url("https://api.telegram.org/bot$botToken/sendDocument")
            .post(requestBody)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun guessMediaType(fileName: String) = when {
        fileName.endsWith(".jpg", true) || fileName.endsWith(".jpeg", true) -> "image/jpeg".toMediaTypeOrNull()
        fileName.endsWith(".png", true) -> "image/png".toMediaTypeOrNull()
        fileName.endsWith(".mp4", true) -> "video/mp4".toMediaTypeOrNull()
        fileName.endsWith(".pdf", true) -> "application/pdf".toMediaTypeOrNull()
        else -> "application/octet-stream".toMediaTypeOrNull()
    }
}
