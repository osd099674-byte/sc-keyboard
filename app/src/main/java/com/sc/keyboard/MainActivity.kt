package com.sc.keyboard

import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Keyboard appearance, guard, bypass, and alert settings. */
class MainActivity : Activity() {
    private lateinit var protectionStatus: TextView
    private lateinit var adminStatus: TextView
    private lateinit var trialStatus: TextView
    private lateinit var protectionButton: Button
    private var returnedFromPermissionSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProtectionConfig.ensureTrialStarted(this)
        val config = KeyboardAppearanceConfig.read(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(Color.rgb(18, 18, 18))
        }
        content.addView(
            TextView(this).apply {
                text = getString(R.string.app_name)
                textSize = 24f
                setTextColor(Color.WHITE)
            },
            matchWidthWrapHeight()
        )
        content.addView(
            TextView(this).apply {
                text = "Keyboard appearance"
                textSize = 16f
                setTextColor(Color.LTGRAY)
                setPadding(0, dp(8), 0, dp(16))
            },
            matchWidthWrapHeight()
        )

        content.addView(sectionTitle("Keyboard size"))
        val sizeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        KeyboardSizePreset.entries.forEach { preset ->
            sizeGroup.addView(radioButton(preset.title, preset.ordinal + 1))
        }
        sizeGroup.check(config.sizePreset.ordinal + 1)
        sizeGroup.setOnCheckedChangeListener { _, checkedId ->
            KeyboardSizePreset.entries
                .firstOrNull { it.ordinal + 1 == checkedId }
                ?.let { KeyboardAppearanceConfig.saveSizePreset(this, it) }
        }
        content.addView(sizeGroup, matchWidthWrapHeight())

        content.addView(sectionTitle("Dark background theme"))
        val themeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        KeyboardThemePreset.entries.forEach { preset ->
            themeGroup.addView(radioButton(preset.title, preset.ordinal + 101))
        }
        themeGroup.check(config.themePreset.ordinal + 101)
        themeGroup.setOnCheckedChangeListener { _, checkedId ->
            KeyboardThemePreset.entries
                .firstOrNull { it.ordinal + 101 == checkedId }
                ?.let { KeyboardAppearanceConfig.saveThemePreset(this, it) }
        }
        content.addView(themeGroup, matchWidthWrapHeight())

        content.addView(sectionTitle("Keyword blocking"))
        val keywordEngine = KeywordGuardEngine(this)
        val keywordRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(
            TextView(this).apply {
                text = "Test defaults: testblock1 and testblock2. Enter Turn-Off Key 2948 to delete a word."
                textSize = 13f
                setTextColor(Color.LTGRAY)
                setPadding(0, 0, 0, dp(6))
            },
            matchWidthWrapHeight()
        )
        val keywordInput = EditText(this).apply {
            hint = "Add a restricted word or phrase"
            singleLine = true
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
        }
        content.addView(keywordInput, matchWidthWrapHeight())
        content.addView(
            Button(this).apply {
                text = "Add keyword"
                setOnClickListener {
                    val added = keywordEngine.addKeyword(keywordInput.text.toString())
                    if (added) {
                        keywordInput.text.clear()
                        refreshKeywordRows(keywordRows, keywordEngine)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Enter a new word or phrase.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            matchWidthWrapHeight()
        )
        val visibilityButton = Button(this).apply {
            setOnClickListener {
                keywordEngine.setKeywordsVisible(!keywordEngine.areKeywordsVisible())
                text = if (keywordEngine.areKeywordsVisible()) {
                    "Hide restricted words"
                } else {
                    "Show restricted words"
                }
                refreshKeywordRows(keywordRows, keywordEngine)
            }
        }
        content.addView(visibilityButton, matchWidthWrapHeight())
        content.addView(keywordRows, matchWidthWrapHeight())
        refreshKeywordRows(keywordRows, keywordEngine)
        visibilityButton.text = if (keywordEngine.areKeywordsVisible()) {
            "Hide restricted words"
        } else {
            "Show restricted words"
        }

        content.addView(sectionTitle("Banking and payment bypass"))
        content.addView(
            TextView(this).apply {
                text = "Allowlisted apps bypass keyword and clipboard filtering. Enter package names, one per line."
                textSize = 13f
                setTextColor(Color.LTGRAY)
                setPadding(0, 0, 0, dp(6))
            },
            matchWidthWrapHeight()
        )
        val packageInput = EditText(this).apply {
            hint = "Android package names"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setText(BankingBypassPolicy.allowedPackages(this@MainActivity).sorted().joinToString("\n"))
        }
        content.addView(packageInput, matchWidthWrapHeight())
        content.addView(
            Button(this).apply {
                text = "Save bypass apps"
                setOnClickListener {
                    val packages = packageInput.text.toString()
                        .split(',', '\n', ';')
                        .map(String::trim)
                        .filter(String::isNotEmpty)
                    BankingBypassPolicy.saveAllowedPackages(this@MainActivity, packages)
                    Toast.makeText(this@MainActivity, "Bypass apps saved.", Toast.LENGTH_SHORT).show()
                }
            },
            matchWidthWrapHeight()
        )

        content.addView(sectionTitle("Blocked-word alert"))
        val selectedAlertMode = AlertController.readMode(this)
        val alertGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        AlertMode.entries.forEachIndexed { index, mode ->
            alertGroup.addView(radioButton(mode.label, index + 201))
        }
        alertGroup.check(AlertMode.entries.indexOf(selectedAlertMode) + 201)
        alertGroup.setOnCheckedChangeListener { _, checkedId ->
            AlertMode.entries.getOrNull(checkedId - 201)
                ?.let { AlertController.saveMode(this, it) }
        }
        content.addView(alertGroup, matchWidthWrapHeight())

        content.addView(sectionTitle("Lockdown and device admin"))
        protectionStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, dp(4))
        }
        content.addView(protectionStatus, matchWidthWrapHeight())
        adminStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, dp(4))
        }
        content.addView(adminStatus, matchWidthWrapHeight())
        protectionButton = Button(this).apply {
            setOnClickListener {
                if (ProtectionConfig.isProtectionEnabled(this@MainActivity)) {
                    requestProtectionDisable()
                } else {
                    beginProtectionSetup()
                }
            }
        }
        content.addView(protectionButton, matchWidthWrapHeight())

        content.addView(sectionTitle("Local free trial"))
        trialStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.LTGRAY)
        }
        content.addView(trialStatus, matchWidthWrapHeight())
        val trialDurationInput = EditText(this).apply {
            hint = "Trial duration in days (1–365)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(ProtectionConfig.trialDurationDays(this@MainActivity).toString())
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
        }
        content.addView(trialDurationInput, matchWidthWrapHeight())
        content.addView(
            Button(this).apply {
                text = "Save trial duration"
                setOnClickListener {
                    val days = trialDurationInput.text.toString().toIntOrNull()
                    if (days != null && ProtectionConfig.setTrialDurationDays(this@MainActivity, days)) {
                        refreshProtectionStatus()
                        Toast.makeText(this@MainActivity, "Trial duration saved.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@MainActivity, "Enter a value from 1 to 365.", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            matchWidthWrapHeight()
        )

        content.addView(
            TextView(this).apply {
                text = "Protection monitors the default keyboard and Settings foreground state while enabled."
                textSize = 13f
                setTextColor(Color.LTGRAY)
                setPadding(0, dp(12), 0, 0)
            },
            matchWidthWrapHeight()
        )

        setContentView(ScrollView(this).apply { addView(content) })
        returnedFromPermissionSettings =
            ProtectionConfig.isSetupPending(this) &&
                ProtectionConfig.setupStage(this) in setOf(
                    ProtectionConfig.SetupStage.OVERLAY,
                    ProtectionConfig.SetupStage.USAGE_ACCESS
                )
        refreshProtectionStatus()
        window.decorView.post {
            if (!ProtectionConfig.wasOnboardingPromptShown(this) &&
                !ProtectionConfig.isAdminActive(this)
            ) {
                showOnboardingActivationPrompt()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (returnedFromPermissionSettings) {
            returnedFromPermissionSettings = false
            handleReturnedPermissionSettings()
        }
        if (::protectionStatus.isInitialized) refreshProtectionStatus()
    }

    override fun onPause() {
        if (ProtectionConfig.isSetupPending(this) &&
            ProtectionConfig.setupStage(this) in setOf(
                ProtectionConfig.SetupStage.OVERLAY,
                ProtectionConfig.SetupStage.USAGE_ACCESS
            )
        ) {
            returnedFromPermissionSettings = true
        }
        super.onPause()
    }

    @Deprecated("Uses the Activity result API for the platform device-admin prompt.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_DEVICE_ADMIN) return
        ProtectionConfig.setSetupStage(this, ProtectionConfig.SetupStage.NONE)
        if (ProtectionConfig.isAdminActive(this)) {
            continueProtectionSetup()
        } else {
            ProtectionConfig.setSetupPending(this, false)
            Toast.makeText(this, "Device admin activation was not completed.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showOnboardingActivationPrompt() {
        ProtectionConfig.markOnboardingPromptShown(this)
        AlertDialog.Builder(this)
            .setTitle("Set up SC keyboard protection")
            .setMessage("Protection needs Device Admin, overlay access, and a Master Key check. You can skip setup and enable it later.")
            .setNegativeButton("Not now", null)
            .setPositiveButton("Set up") { _, _ -> beginProtectionSetup() }
            .show()
    }

    private fun beginProtectionSetup() {
        ProtectionConfig.setSetupPending(this, true)
        val masterKeyInput = EditText(this).apply {
            hint = "Master Key"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            maxLines = 1
        }
        AlertDialog.Builder(this)
            .setTitle("Verify Master Key")
            .setMessage("Enter the Master Key to continue to Device Admin activation.")
            .setView(masterKeyInput)
            .setNegativeButton("Cancel") { _, _ ->
                ProtectionConfig.setSetupPending(this, false)
            }
            .setPositiveButton("Continue") { _, _ ->
                if (ProtectionConfig.verifyMasterKey(masterKeyInput.text.toString())) {
                    requestDeviceAdminActivation()
                } else {
                    ProtectionConfig.setSetupPending(this, false)
                    Toast.makeText(this, "Incorrect Master Key.", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun requestDeviceAdminActivation() {
        if (ProtectionConfig.isAdminActive(this)) {
            continueProtectionSetup()
            return
        }
        val adminComponent = ComponentName(this, DeviceAdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "SC keyboard registers its protection receiver. It does not request password, wipe, or device-lock policies."
            )
        }
        ProtectionConfig.setSetupStage(this, ProtectionConfig.SetupStage.ADMIN)
        startActivityForResult(intent, REQUEST_DEVICE_ADMIN)
    }

    private fun continueProtectionSetup() {
        if (!ProtectionConfig.isAdminActive(this)) {
            ProtectionConfig.setSetupPending(this, false)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            ProtectionConfig.setSetupStage(this, ProtectionConfig.SetupStage.OVERLAY)
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
            return
        }
        if (!hasUsageStatsAccess()) {
            showUsageAccessPrompt()
            return
        }
        completeProtectionSetup()
    }

    private fun showUsageAccessPrompt() {
        AlertDialog.Builder(this)
            .setTitle("Usage Access backup")
            .setMessage("Usage Access lets SC keyboard detect when Android Settings is foregrounded while another keyboard is selected. You can continue without this backup check.")
            .setNegativeButton("Continue without backup") { _, _ ->
                completeProtectionSetup()
            }
            .setPositiveButton("Open Usage Access") { _, _ ->
                ProtectionConfig.setSetupStage(this, ProtectionConfig.SetupStage.USAGE_ACCESS)
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            .show()
    }

    private fun handleReturnedPermissionSettings() {
        if (!ProtectionConfig.isSetupPending(this)) return
        when (ProtectionConfig.setupStage(this)) {
            ProtectionConfig.SetupStage.OVERLAY -> {
                ProtectionConfig.setSetupStage(this, ProtectionConfig.SetupStage.NONE)
                if (Settings.canDrawOverlays(this)) {
                    continueProtectionSetup()
                } else {
                    ProtectionConfig.setSetupPending(this, false)
                    Toast.makeText(this, "Overlay access is required for the warning panel.", Toast.LENGTH_LONG).show()
                }
            }
            ProtectionConfig.SetupStage.USAGE_ACCESS -> {
                ProtectionConfig.setSetupStage(this, ProtectionConfig.SetupStage.NONE)
                if (hasUsageStatsAccess()) {
                    completeProtectionSetup()
                } else {
                    completeProtectionSetup()
                    Toast.makeText(this, "Enabled without the Usage Access backup check.", Toast.LENGTH_LONG).show()
                }
            }
            else -> Unit
        }
    }

    private fun completeProtectionSetup() {
        if (!ProtectionConfig.isAdminActive(this) || !Settings.canDrawOverlays(this)) {
            ProtectionConfig.setSetupPending(this, false)
            Toast.makeText(this, "Device Admin and overlay access are required.", Toast.LENGTH_LONG).show()
            return
        }
        ProtectionConfig.setSetupPending(this, false)
        ProtectionConfig.setProtectionEnabled(this, true)
        ProtectionConfig.setMonitorStartError(this, false)
        startWatchService()
        refreshProtectionStatus()
        Toast.makeText(this, "SC keyboard protection enabled.", Toast.LENGTH_SHORT).show()
    }

    private fun requestProtectionDisable() {
        val keyInput = EditText(this).apply {
            hint = "Turn-Off Key"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            maxLines = 1
        }
        AlertDialog.Builder(this)
            .setTitle("Disable protection")
            .setMessage("Enter the Turn-Off Key to stop monitoring and remove Device Admin.")
            .setView(keyInput)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Disable") { _, _ ->
                if (ProtectionConfig.verifyTurnOffKey(keyInput.text.toString())) {
                    ProtectionConfig.setProtectionEnabled(this, false)
                    ProtectionConfig.clearBypassWindow(this)
                    stopService(Intent(this, KeyboardWatchService::class.java))
                    val manager = getSystemService(DevicePolicyManager::class.java)
                    val component = ComponentName(this, DeviceAdminReceiver::class.java)
                    if (manager?.isAdminActive(component) == true) {
                        manager.removeActiveAdmin(component)
                    }
                    refreshProtectionStatus()
                    Toast.makeText(this, "Protection disabled.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Incorrect Turn-Off Key.", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun startWatchService() {
        val intent = Intent(this, KeyboardWatchService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            ProtectionConfig.setMonitorStartError(this, false)
        } catch (_: IllegalStateException) {
            ProtectionConfig.setMonitorStartError(this, true)
            Toast.makeText(this, "Android did not allow the monitor service to start.", Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            ProtectionConfig.setMonitorStartError(this, true)
            Toast.makeText(this, "Monitor permissions are incomplete.", Toast.LENGTH_LONG).show()
        }
    }

    private fun hasUsageStatsAccess(): Boolean {
        val appOps = getSystemService(AppOpsManager::class.java) ?: return false
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun refreshProtectionStatus() {
        val enabled = ProtectionConfig.isProtectionEnabled(this)
        val adminEnabled = ProtectionConfig.isAdminActive(this)
        val overlayEnabled = Settings.canDrawOverlays(this)
        val usageAccessEnabled = hasUsageStatsAccess()
        protectionStatus.text = when {
            ProtectionConfig.hasMonitorStartError(this) ->
                "Protection monitor did not start. Check system restrictions and try again."
            enabled -> "Protection: active"
            else -> "Protection: off"
        }
        adminStatus.text = "Device Admin: ${if (adminEnabled) "active" else "inactive"}  ·  " +
            "Overlay: ${if (overlayEnabled) "allowed" else "not allowed"}  ·  " +
            "Usage Access: ${if (usageAccessEnabled) "allowed" else "optional / not allowed"}"
        protectionButton.text = if (enabled) "Disable protection" else "Enable Lockdown"
        val trial = ProtectionConfig.trialStatus(this)
        trialStatus.text = if (trial.active) {
            "Trial active · ${trial.daysRemaining} days remaining of ${trial.durationDays}"
        } else {
            "Trial expired · configured for ${trial.durationDays} days"
        }
    }

    private fun refreshKeywordRows(rows: LinearLayout, engine: KeywordGuardEngine) {
        rows.removeAllViews()
        val visible = engine.areKeywordsVisible()
        engine.keywords().sorted().forEach { keyword ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                TextView(this).apply {
                    text = if (visible) keyword else "Hidden keyword"
                    textSize = 15f
                    setTextColor(Color.WHITE)
                    setPadding(0, dp(4), 0, dp(4))
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(
                Button(this).apply {
                    text = "Delete"
                    setOnClickListener {
                        requestKeywordDeletion(engine, keyword, rows)
                    }
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            rows.addView(row, matchWidthWrapHeight())
        }
    }

    private fun requestKeywordDeletion(
        engine: KeywordGuardEngine,
        keyword: String,
        rows: LinearLayout
    ) {
        val keyInput = EditText(this).apply {
            hint = "Turn-Off Key"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            maxLines = 1
        }
        AlertDialog.Builder(this)
            .setTitle("Delete restricted word")
            .setMessage("Enter the Turn-Off Key to remove this word.")
            .setView(keyInput)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                if (engine.removeKeyword(keyword, keyInput.text.toString())) {
                    refreshKeywordRows(rows, engine)
                } else {
                    Toast.makeText(this, "Incorrect Turn-Off Key.", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun sectionTitle(title: String) = TextView(this).apply {
        text = title
        textSize = 18f
        setTextColor(Color.WHITE)
        setPadding(0, dp(12), 0, dp(4))
    }

    private fun radioButton(label: String, id: Int) = RadioButton(this).apply {
        this.id = id
        text = label
        textSize = 15f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun matchWidthWrapHeight() =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_DEVICE_ADMIN = 4102
    }
}
