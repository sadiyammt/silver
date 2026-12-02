package com.example.telegrambackup

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.telegrambackup.databinding.ActivityLockBinding

/**
 * অ্যাপ ওপেন করার সময় এই স্ক্রিনটা সবার আগে দেখায়।
 * প্রথমবার: ব্যবহারকারীকে নতুন PIN সেট করতে বলে (দুইবার লিখিয়ে কনফার্ম করে)।
 * পরেরবার থেকে: সেভ করা PIN-এর সাথে মিলিয়ে দেখে, মিললে তবেই MainActivity খোলে।
 */
class LockActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLockBinding
    private lateinit var prefs: PrefsManager
    private var isSetupMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLockBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        isSetupMode = !prefs.isPinSet()

        showColorfulAppName()

        if (isSetupMode) {
            binding.txtLockTitle.text = "Set a new PIN"
            binding.txtLockSubtitle.text = "Choose a 4-6 digit PIN, you'll need it to open the app"
            binding.layoutConfirmPin.visibility = android.view.View.VISIBLE
            binding.btnUnlock.text = "Set PIN"
        } else {
            binding.txtLockTitle.text = "Unlock with PIN"
            binding.txtLockSubtitle.text = "Enter your PIN to open the app"
            binding.layoutConfirmPin.visibility = android.view.View.GONE
            binding.btnUnlock.text = "Unlock"
        }

        binding.btnUnlock.setOnClickListener {
            if (isSetupMode) handleSetup() else handleUnlock()
        }

        // PIN ভুলে গেলে পুরো অ্যাপের সেটিংস (টোকেন, চ্যাট আইডি, PIN) রিসেট করার সুযোগ
        binding.txtLockSubtitle.setOnLongClickListener {
            showResetConfirmation()
            true
        }

        // আগে থেকে লক করা থাকলে (অ্যাপ বন্ধ করে আবার খোলা হলেও) কাউন্টডাউন আবার দেখানো
        val now = System.currentTimeMillis()
        if (prefs.pinLockedUntil > now) {
            startLockCountdown(prefs.pinLockedUntil - now)
        }
    }

    /** "Syncro" লেখাটা Google-এর নিজস্ব ৪টা ব্র্যান্ড কালারের সিকোয়েন্সে (নীল-লাল-হলুদ-নীল-সবুজ-লাল) দেখায় */
    private fun showColorfulAppName() {
        val name = "Syncro"
        val googleColors = listOf(
            Color.parseColor("#4285F4"), // নীল
            Color.parseColor("#EA4335"), // লাল
            Color.parseColor("#FBBC05"), // হলুদ
            Color.parseColor("#4285F4"), // নীল
            Color.parseColor("#34A853"), // সবুজ
            Color.parseColor("#EA4335")  // লাল
        )
        val spannable = SpannableString(name)
        name.forEachIndexed { index, _ ->
            val color = googleColors[index % googleColors.size]
            spannable.setSpan(ForegroundColorSpan(color), index, index + 1, 0)
        }
        binding.txtAppName.text = spannable
    }

    private fun handleSetup() {
        val pin = binding.editPin.text.toString()
        val confirm = binding.editPinConfirm.text.toString()

        when {
            pin.length < 4 -> showError("PIN must be at least 4 digits")
            pin != confirm -> showError("PINs do not match")
            else -> {
                prefs.setPin(pin)
                Toast.makeText(this, "PIN set successfully", Toast.LENGTH_SHORT).show()
                goToMain()
            }
        }
    }

    private fun handleUnlock() {
        val now = System.currentTimeMillis()
        if (now < prefs.pinLockedUntil) {
            startLockCountdown(prefs.pinLockedUntil - now)
            return
        }

        val pin = binding.editPin.text.toString()
        if (prefs.verifyPin(pin)) {
            prefs.failedPinAttempts = 0
            goToMain()
        } else {
            prefs.failedPinAttempts += 1
            if (prefs.failedPinAttempts >= 5) {
                prefs.pinLockedUntil = System.currentTimeMillis() + 2 * 60 * 1000L
                prefs.failedPinAttempts = 0
                startLockCountdown(2 * 60 * 1000L)
            } else {
                showError("ভুল PIN, আবার চেষ্টা করুন (${5 - prefs.failedPinAttempts} বার বাকি)")
            }
            binding.editPin.text?.clear()
        }
    }

    /** লক চলাকালীন বাটন ও ইনপুট বন্ধ রাখে আর কাউন্টডাউন দেখায়; শেষ হলে আবার চেষ্টা করতে দেয় */
    private fun startLockCountdown(durationMs: Long) {
        binding.btnUnlock.isEnabled = false
        binding.editPin.isEnabled = false

        object : CountDownTimer(durationMs, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val seconds = (millisUntilFinished / 1000) % 60
                val minutes = millisUntilFinished / 1000 / 60
                showError("অনেকবার ভুল PIN — আবার চেষ্টা করুন %d:%02d পরে".format(minutes, seconds))
            }

            override fun onFinish() {
                showError("")
                binding.btnUnlock.isEnabled = true
                binding.editPin.isEnabled = true
            }
        }.start()
    }

    private fun showError(message: String) {
        binding.txtError.text = message
    }

    private fun goToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    /** ৩ সেকেন্ড সাবটাইটেলে লং-প্রেস করলে এই কনফার্মেশন ডায়ালগ আসে — ভুলে যাওয়া PIN-এর জন্য নিরাপত্তা জাল */
    private fun showResetConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("Reset PIN?")
            .setMessage("This will erase your saved Bot Token, Chat ID and PIN. You'll need to set everything up again.")
            .setPositiveButton("Reset") { _, _ ->
                getSharedPreferences("telegram_backup_prefs", MODE_PRIVATE).edit().clear().apply()
                recreate()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
