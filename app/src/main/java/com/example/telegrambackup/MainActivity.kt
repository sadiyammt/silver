package com.example.telegrambackup

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.telegrambackup.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)

        // আগে থেকে কিছু সেভ করা না থাকলে, Config.kt-এ দেওয়া ডিফল্ট টোকেন/চ্যাট আইডি
        // থাকলে সেটা অটো-ফিল করে সরাসরি সেভও করে রাখা হয়
        if (!prefs.isConfigured() && Config.DEFAULT_BOT_TOKEN.isNotBlank() && Config.DEFAULT_CHAT_ID.isNotBlank()) {
            prefs.botToken = Config.DEFAULT_BOT_TOKEN
            prefs.chatId = Config.DEFAULT_CHAT_ID
        }

        binding.editBotToken.setText(prefs.botToken)
        binding.editChatId.setText(prefs.chatId)
        binding.editBotToken2.setText(prefs.botToken2)
        binding.editChatId2.setText(prefs.chatId2)
        updateStatusText()

        binding.btnSave.setOnClickListener {
            prefs.botToken = binding.editBotToken.text.toString().trim()
            prefs.chatId = binding.editChatId.text.toString().trim()
            prefs.botToken2 = binding.editBotToken2.text.toString().trim()
            prefs.chatId2 = binding.editChatId2.text.toString().trim()
        }

        binding.btnOpenSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        // একটাই বাটন — চালু থাকলে চাপলে বন্ধ হবে, বন্ধ থাকলে চাপলে চালু হবে
        binding.btnToggleBackup.setOnClickListener {
            if (prefs.isRunning) {
                stopService(Intent(this, BackupForegroundService::class.java))
                prefs.isRunning = false
                ServiceWatchdogWorker.cancel(this)
            } else {
                if (!prefs.isConfigured()) {
                    binding.txtStatus.text = "Save your Bot Token and Chat ID first"
                    return@setOnClickListener
                }
                val intent = Intent(this, BackupForegroundService::class.java)
                ContextCompat.startForegroundService(this, intent)
                prefs.isRunning = true
                ServiceWatchdogWorker.schedule(this) // নিয়মিত চেক করে সার্ভিস বন্ধ হয়ে গেলে আবার চালু করবে
            }
            updateStatusText()
        }
    }

    private fun updateStatusText() {
        if (prefs.isRunning) {
            binding.txtStatus.text = "Running — backing up"
            binding.statusDot.setBackgroundResource(R.drawable.dot_on)
            binding.btnToggleBackup.text = "■  Stop Backup"
            binding.btnToggleBackup.setBackgroundColor(
                ContextCompat.getColor(this, R.color.status_on)
            )
        } else {
            binding.txtStatus.text = "Stopped"
            binding.statusDot.setBackgroundResource(R.drawable.dot_off)
            binding.btnToggleBackup.text = "▶  Start Backup"
            binding.btnToggleBackup.setBackgroundColor(
                ContextCompat.getColor(this, R.color.status_off_red)
            )
        }
    }
}
