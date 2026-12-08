package com.ionicexample.myapplication

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.egym.capacitor.mwanavigation.EgymMwa
import com.egym.capacitor.mwanavigation.EgymMwaOpenOptions
import com.egym.capacitor.mwanavigation.EgymMwaOpenStatus
import java.util.Date

private val appIds = mapOf(
    "bioage" to "068a3720",
    "workouts" to "851e0894",
    "nfc" to "dcbe378a",
    // The web reference MWA (egym/mwa-reference) demos the EGYM plugins, the MWA navigation plugin among them.
    "reference" to "9d727e58",
)

/** The MWAs that the picked RMWA profile opens; the others keep their usual context. */
private val rmwaApps = setOf("workouts", "bioage")

class MainActivity : AppCompatActivity() {
    private lateinit var profilePicker: Spinner
    private lateinit var profileStatus: TextView
    private var profileFiles: List<RmwaProfileFile> = emptyList()

    /** The picked profile file, or null for the sample context. */
    private val pickedProfileFile: RmwaProfileFile?
        get() = profileFiles.getOrNull(profilePicker.selectedItemPosition - 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BmaLogin.isEnabled && BmaLogin.session == null) {
            startActivity(Intent(this, BmaLoginActivity::class.java))
            finish()
            return
        }
        enableEdgeToEdge()
        setContentView(R.layout.main_activity)
        HostMessages.start(this)
        setUpProfilePicker()

        findViewById<Button>(R.id.btnOpenBioage).setOnClickListener { openMwa("bioage") }
        findViewById<Button>(R.id.btnOpenWorkouts).setOnClickListener { openMwa("workouts") }
        findViewById<Button>(R.id.btnOpenNfc).setOnClickListener { openMwa("nfc") }
        findViewById<Button>(R.id.btnOpenReference).setOnClickListener { openMwa("reference") }
    }

    override fun onResume() {
        super.onResume()
        // A token can expire while the app is in the background.
        if (::profileStatus.isInitialized) showProfileStatus()
    }

    private fun setUpProfilePicker() {
        profileFiles = RmwaProfiles.load(this)
        profilePicker = findViewById(R.id.profilePicker)
        profileStatus = findViewById(R.id.profileStatus)
        val labels = listOf(getString(R.string.rmwa_sample_context)) + profileFiles.map { file ->
            when (file) {
                is RmwaProfileFile.Valid -> file.profile.profileId
                is RmwaProfileFile.Invalid -> getString(R.string.rmwa_invalid_entry, file.fileName)
            }
        }
        profilePicker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        profilePicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = showProfileStatus()
            override fun onNothingSelected(parent: AdapterView<*>?) = showProfileStatus()
        }
        showProfileStatus()
    }

    private fun showProfileStatus() {
        profileStatus.text = when (val file = pickedProfileFile) {
            null -> getString(
                if (profileFiles.isEmpty()) R.string.rmwa_sample_status_no_profiles else R.string.rmwa_sample_status
            )
            is RmwaProfileFile.Invalid -> invalidMessage(file)
            is RmwaProfileFile.Valid -> {
                val profile = file.profile
                if (profile.isExpired()) {
                    expiredMessage(profile)
                } else {
                    val status = getString(
                        R.string.rmwa_valid_status,
                        profile.clientId,
                        profile.environment,
                        profile.channel,
                        expiryTime(profile),
                    )
                    if (profile.environment == "production") {
                        getString(R.string.rmwa_production_warning) + "\n" + status
                    } else {
                        status
                    }
                }
            }
        }
    }

    private fun invalidMessage(file: RmwaProfileFile.Invalid) =
        getString(R.string.rmwa_invalid_status, file.fileName, file.reason)

    private fun expiredMessage(profile: RmwaProfile) =
        getString(R.string.rmwa_expired_status, profile.profileId, expiryTime(profile))

    private fun expiryTime(profile: RmwaProfile): String =
        DateFormat.getTimeFormat(this).format(Date(profile.expiresAt * 1000))

    /** The package shows the MWA full screen, loads its live update first and closes it on dismiss or back. */
    private fun openMwa(app: String) {
        val appId = appIds.getValue(app)
        val startingRoute = if (app == "reference") "/home" else "/$app/home"
        val profileFile = if (app in rmwaApps) pickedProfileFile else null
        // Never open with another identity than the picked profile.
        when {
            profileFile is RmwaProfileFile.Invalid -> return refuseToOpen(app, invalidMessage(profileFile))
            profileFile is RmwaProfileFile.Valid && profileFile.profile.isExpired() ->
                return refuseToOpen(app, expiredMessage(profileFile.profile))
        }
        val profile = (profileFile as? RmwaProfileFile.Valid)?.profile
        val bmaSession = if (profile == null && BmaLogin.runsLoggedIn(app)) BmaLogin.session else null
        val channel = when {
            profile != null -> profile.channel
            bmaSession != null -> BuildConfig.BMA_LIVE_UPDATE_CHANNEL
            app == "reference" -> REFERENCE_CHANNEL
            else -> "reference"
        }
        val options = EgymMwaOpenOptions(
            appId = appId,
            channel = channel,
            startingRoute = startingRoute,
            initialContext = profile?.initialContext(startingRoute)
                ?: bmaSession?.initialContext(app)
                ?: sampleContext(startingRoute),
            // app/build.gradle can bundle a build from Appflow into assets/<appId>-<channel>.
            startDir = "$appId-$channel",
        )
        val status = EgymMwa.open(this, options) { reason ->
            HostMessages.screenSession = null
            Log.i(TAG, "$app closed by ${reason.value}")
        }
        if (status == EgymMwaOpenStatus.OPENED) {
            HostMessages.screenSession = bmaSession
        } else {
            Log.w(TAG, "$app did not open: $status")
        }
    }

    private fun refuseToOpen(app: String, message: String) {
        Log.w(TAG, "$app did not open: $message")
        showProfileStatus()
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun sampleContext(startingRoute: String): Map<String, String> = mapOf(
        "startingRoute" to startingRoute,
        "email" to "email@example.com",
        "firstName" to "Oleksandr",
        "lastName" to "Usyk",
        "gymLocation" to "10001", // external gym id
        "gender" to "FEMALE", // MALE, FEMALE
        "measurementSystem" to "METRIC", // METRIC, IMPERIAL
        "dateOfBirth" to "1968-09-09",
        "language" to "de-DE",
    )

    private companion object {
        const val TAG = "MainActivity"
        const val REFERENCE_CHANNEL = "develop"
    }
}
