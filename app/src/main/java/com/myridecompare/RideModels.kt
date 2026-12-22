package com.myridecompare

import android.graphics.Rect

data class AppProfile(
    val packageName: String,
    val displayName: String,
    val enabled: Boolean = true,
    val rideEntryKeywords: List<String>,
    val pickupKeywords: List<String>,
    val destinationKeywords: List<String>,
    val standardCarKeywords: List<String>,
    val confirmKeywords: List<String>,
    // Optional user-calibrated resource IDs or exact text overrides from the Inspector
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
    INSPECTING,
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

data class CapturedNode(
    val id: Int,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val bounds: Rect,
) {
    val bestSelector: String
        get() = viewId.ifBlank { text.ifBlank { contentDescription } }

    val displaySummary: String
        get() {
            val label = text.ifBlank { contentDescription }.ifBlank { "(no text)" }
            val shortId = viewId.substringAfterLast('/')
            return if (shortId.isNotBlank()) "$label  [$shortId]" else label
        }
}
