package com.example.telegrambackup

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.telegrambackup.databinding.ActivitySettingsBinding

/**
 * পারমিশন-সংক্রান্ত সব কাজ (গ্রান্ট পারমিশন, Device Admin, ব্যাটারি, আনরেস্ট্রিকটেড ডেটা,
 * রেস্ট্রিকটেড সেটিংস) আর "স্কিপ ফাইল টাইপস" — এই সব এখন মূল স্ক্রিন থেকে সরিয়ে এখানে আনা হয়েছে।
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: PrefsManager

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* ফলাফল হ্যান্ডল করার দরকার নেই, ইউজার আবার বাটনে চাপলে আবার চেক হবে */ }

    private val deviceAdminLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { updateDeviceAdminButtonText() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)

        binding.editSkipExtensions.setText(prefs.skipExtensionsCsv)

        binding.btnGrantPermissions.setOnClickListener { requestNeededPermissions() }

        binding.btnDeviceAdmin.setOnClickListener { toggleDeviceAdmin() }
        updateDeviceAdminButtonText()

        binding.btnBatteryOptimization.setOnClickListener { requestIgnoreBatteryOptimizations() }

        binding.btnUnrestrictedData.setOnClickListener {
            Toast.makeText(
                this,
                "অ্যাপ ইনফো খুলছে — 'Mobile data & Wi-Fi' এ গিয়ে 'Unrestricted data usage' অন করুন",
                Toast.LENGTH_LONG
            ).show()
            openAppInfoSettings()
        }

        binding.btnRestrictedSettings.setOnClickListener {
            Toast.makeText(
                this,
                "অ্যাপ ইনফো খুলছে — উপরে ডান দিকের ⋮ (তিন ডট) মেনু থেকে 'Allow restricted settings' চাপুন",
                Toast.LENGTH_LONG
            ).show()
            openAppInfoSettings()
        }

        binding.btnSaveSkipExtensions.setOnClickListener {
            prefs.skipExtensionsCsv = binding.editSkipExtensions.text.toString().trim()
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppInfoSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(intent)
    }

    private fun deviceAdminComponent(): ComponentName =
        ComponentName(this, BackupDeviceAdminReceiver::class.java)

    private fun isDeviceAdminActive(): Boolean {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(deviceAdminComponent())
    }

    private fun toggleDeviceAdmin() {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val component = deviceAdminComponent()

        if (isDeviceAdminActive()) {
            dpm.removeActiveAdmin(component)
            Toast.makeText(this, "Uninstall protection disabled", Toast.LENGTH_SHORT).show()
            updateDeviceAdminButtonText()
        } else {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "This prevents the app from being accidentally uninstalled. " +
                        "You can turn it off anytime from this same button."
                )
            }
            deviceAdminLauncher.launch(intent)
        }
    }

    private fun updateDeviceAdminButtonText() {
        binding.btnDeviceAdmin.text = if (isDeviceAdminActive()) {
            "🛡️  Disable Uninstall Protection"
        } else {
            "🛡️  Enable Uninstall Protection"
        }
    }

    private fun requestIgnoreBatteryOptimizations() {
        val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "Already allowed to run freely", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(intent)
    }

    private fun requestNeededPermissions() {
        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.READ_MEDIA_IMAGES
            permissions += Manifest.permission.READ_MEDIA_VIDEO
            permissions += Manifest.permission.READ_MEDIA_AUDIO
            permissions += Manifest.permission.POST_NOTIFICATIONS
        } else {
            permissions += Manifest.permission.READ_EXTERNAL_STORAGE
        }

        permissionLauncher.launch(permissions.toTypedArray())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !android.os.Environment.isExternalStorageManager()
        ) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
        }
    }
}
