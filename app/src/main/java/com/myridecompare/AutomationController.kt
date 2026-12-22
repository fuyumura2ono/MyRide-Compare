package com.myridecompare

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object AutomationController {
    private val _profiles = MutableStateFlow(AppConfigStore.defaultProfiles)
    val profiles: StateFlow<List<AppProfile>> = _profiles.asStateFlow()

    private val _fares = MutableStateFlow<List<FareResult>>(emptyList())
    val fares: StateFlow<List<FareResult>> = _fares.asStateFlow()

    private val _runMode = MutableStateFlow(RunMode.IDLE)
    val runMode: StateFlow<RunMode> = _runMode.asStateFlow()

    private val _statusText = MutableStateFlow("Ready")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _accentColor = MutableStateFlow(AccentColor.EMERALD)
    val accentColor: StateFlow<AccentColor> = _accentColor.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    var useCurrentGps: Boolean = true
        private set
    var pickupText: String = ""
        private set
    var destinationText: String = ""
        private set

    private var queue: ArrayDeque<AppProfile> = ArrayDeque()
    private var totalInRun: Int = 0
    var activeProfile: AppProfile? = null
        private set
    var activeStep: AppStep = AppStep.OPEN_RIDE_ENTRY
    var bookingTargetLabel: String = ""
        private set
    var stepStartedAtMs: Long = 0L
    var appStartedAtMs: Long = 0L

    fun init(context: Context) {
        _profiles.value = AppConfigStore.load(context)
        _themeMode.value = AppConfigStore.loadThemeMode(context)
        _accentColor.value = AppConfigStore.loadAccentColor(context)
        _searchHistory.value = AppConfigStore.loadHistory(context)
        _serviceConnected.value = isAccessibilityEnabled(context)
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        _themeMode.value = mode
        AppConfigStore.saveThemeMode(context, mode)
    }

    fun setAccentColor(context: Context, accent: AccentColor) {
        _accentColor.value = accent
        AppConfigStore.saveAccentColor(context, accent)
    }

    fun recordSearchHistory(context: Context, destination: String) {
        val clean = destination.trim()
        if (clean.isBlank()) return
        val next = (listOf(clean) + _searchHistory.value.filterNot { it.equals(clean, ignoreCase = true) }).take(10)
        _searchHistory.value = next
        AppConfigStore.saveHistory(context, next)
    }

    fun clearSearchHistory(context: Context) {
        _searchHistory.value = emptyList()
        AppConfigStore.saveHistory(context, emptyList())
    }

    fun setServiceConnected(connected: Boolean) {
        _serviceConnected.value = connected
    }

    fun updateProfile(context: Context, updated: AppProfile) {
        _profiles.update { list ->
            val next = list.map { if (it.packageName == updated.packageName) updated else it }
            AppConfigStore.save(context, next)
            next
        }
    }

    /** Resets all selectors to verified built-in defaults and refreshes installed-app status. */
    fun autoCalibrate(context: Context): String {
        val currentEnabled = _profiles.value.associate { it.packageName to it.enabled }
        val reset = AppConfigStore.defaultProfiles.map { def ->
            def.copy(enabled = currentEnabled[def.packageName] ?: true)
        }
        AppConfigStore.save(context, reset)
        _profiles.value = reset
        val installed = reset.count { isInstalled(context, it.packageName) }
        val msg = "Auto-calibrated $installed/${reset.size} apps"
        _statusText.value = msg
        return msg
    }

    fun isInstalled(context: Context, packageName: String): Boolean {
        return context.packageManager.getLaunchIntentForPackage(packageName) != null
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        val expected = "${context.packageName}/${RideAccessibilityService::class.java.name}"
        while (splitter.hasNext()) {
            val svc = splitter.next()
            if (svc.equals(expected, ignoreCase = true)) return true
        }
        return false
    }

    fun startComparison(
        context: Context,
        useGps: Boolean,
        pickup: String,
        destination: String,
    ): String? {
        if (!isAccessibilityEnabled(context)) {
            return "Enable MyRide Compare in Accessibility Settings first."
        }
        if (destination.isBlank()) {
            return "Enter a destination first."
        }
        if (!useGps && pickup.isBlank()) {
            return "Enter a pickup location or enable Current GPS."
        }

        useCurrentGps = useGps
        pickupText = pickup.trim()
        destinationText = destination.trim()
        recordSearchHistory(context, destinationText)

        val selected = _profiles.value.filter { it.enabled }
        val results = mutableListOf<FareResult>()
        queue = ArrayDeque()

        for (profile in selected) {
            if (isInstalled(context, profile.packageName)) {
                queue.addLast(profile)
                results.add(FareResult(profile.packageName, profile.displayName, status = FareStatus.PENDING))
            } else {
                results.add(
                    FareResult(
                        packageName = profile.packageName,
                        appName = profile.displayName,
                        status = FareStatus.NOT_INSTALLED,
                        message = "Not installed",
                    )
                )
            }
        }

        _fares.value = results
        if (queue.isEmpty()) {
            _statusText.value = "None of the selected apps are installed."
            return _statusText.value
        }

        totalInRun = queue.size
        _runMode.value = RunMode.COMPARING
        launchNextApp(context)
        return null
    }

    fun launchNextApp(context: Context) {
        val next = queue.removeFirstOrNull()
        if (next == null) {
            finishRun(context, "Comparison finished")
            return
        }

        val index = totalInRun - queue.size
        activeProfile = next
        activeStep = AppStep.OPEN_RIDE_ENTRY
        appStartedAtMs = System.currentTimeMillis()
        stepStartedAtMs = appStartedAtMs

        updateFare(next.packageName) {
            it.copy(status = FareStatus.SCRAPING, message = "Reading fare...")
        }
        _statusText.value = "Checking ${next.displayName} ($index/$totalInRun)..."

        val launch = context.packageManager.getLaunchIntentForPackage(next.packageName)
        if (launch == null) {
            updateFare(next.packageName) {
                it.copy(status = FareStatus.NOT_INSTALLED, message = "Cannot launch app")
            }
            launchNextApp(context)
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        context.startActivity(launch)
    }

    fun recordFareAndAdvance(
        context: Context,
        packageName: String,
        priceMyr: Double,
        rawText: String,
        rideLabel: String,
    ) {
        updateFare(packageName) {
            it.copy(
                priceMyr = priceMyr,
                rawPriceText = rawText,
                rideLabel = rideLabel,
                status = FareStatus.OK,
                message = if (rideLabel.isNotBlank()) rideLabel else "Standard ride",
                timestampMs = System.currentTimeMillis(),
            )
        }
        launchNextApp(context)
    }

    fun recordErrorAndAdvance(
        context: Context,
        packageName: String,
        status: FareStatus,
        message: String,
    ) {
        updateFare(packageName) {
            it.copy(status = status, message = message, timestampMs = System.currentTimeMillis())
        }
        launchNextApp(context)
    }

    fun startBookingFlow(context: Context, fare: FareResult): String? {
        if (!isAccessibilityEnabled(context)) {
            return "Enable Accessibility Service first."
        }
        val profile = _profiles.value.firstOrNull { it.packageName == fare.packageName }
            ?: return "Profile not found."
        val launch = context.packageManager.getLaunchIntentForPackage(profile.packageName)
            ?: return "${profile.displayName} is not installed."

        activeProfile = profile
        bookingTargetLabel = fare.rideLabel
        activeStep = AppStep.OPEN_RIDE_ENTRY
        appStartedAtMs = System.currentTimeMillis()
        stepStartedAtMs = appStartedAtMs
        _runMode.value = RunMode.BOOKING_TO_CONFIRM
        _statusText.value = "Opening ${profile.displayName} to confirm screen..."

        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        context.startActivity(launch)
        return null
    }

    fun stop(context: Context) {
        queue.clear()
        finishRun(context, "Stopped")
    }

    fun finishRun(context: Context, message: String) {
        _runMode.value = RunMode.IDLE
        activeProfile = null
        _statusText.value = message
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        context.startActivity(intent)
    }

    private fun updateFare(packageName: String, transform: (FareResult) -> FareResult) {
        _fares.update { list ->
            list.map { if (it.packageName == packageName) transform(it) else it }
        }
    }
}
