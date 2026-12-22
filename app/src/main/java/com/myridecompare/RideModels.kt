package com.myridecompare

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class AccentColor(val label: String, val hex: Long) {
    EMERALD("Emerald", 0xFF006B3F),
    OCEAN("Ocean", 0xFF0B57D0),
    VIOLET("Violet", 0xFF6750A4),
    AMBER("Amber", 0xFFB25E00),
}

data class AppProfile(
    val packageName: String,
    val displayName: String,
    val enabled: Boolean = true,
    val rideEntryKeywords: List<String>,
    val pickupKeywords: List<String>,
    val destinationKeywords: List<String>,
    val standardCarKeywords: List<String>,
    val confirmKeywords: List<String>,
    val rideEntrySelector: String = "",
    val pickupSelector: String = "",
    val destinationSelector: String = "",
    val priceSelector: String = "",
    val confirmSelector: String = "",
)

enum class FareStatus {
    PENDING,
    SCRAPING,
    OK,
    NOT_INSTALLED,
    TIMEOUT,
    ERROR,
}

data class FareResult(
    val packageName: String,
    val appName: String,
    val priceMyr: Double? = null,
    val rawPriceText: String = "",
    val rideLabel: String = "",
    val status: FareStatus = FareStatus.PENDING,
    val message: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
)

enum class RunMode {
    IDLE,
    COMPARING,
    BOOKING_TO_CONFIRM,
}

enum class AppStep {
    OPEN_RIDE_ENTRY,
    SET_PICKUP,
    PICK_PICKUP_SUGGESTION,
    SET_DESTINATION,
    PICK_DEST_SUGGESTION,
    WAIT_FOR_PRICE,
    SELECT_OPTION_AND_STOP,
}
