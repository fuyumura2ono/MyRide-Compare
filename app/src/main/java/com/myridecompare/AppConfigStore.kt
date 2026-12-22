package com.myridecompare

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object AppConfigStore {
    private const val PREFS_NAME = "myride_config"
    private const val KEY_PROFILES = "profiles_json"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_ACCENT_COLOR = "accent_color"
    private const val KEY_SEARCH_HISTORY = "search_history_json"
    private const val MAX_HISTORY = 10

    fun loadHistory(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistory(context: Context, items: List<String>) {
        val arr = JSONArray()
        items.take(MAX_HISTORY).forEach { arr.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_SEARCH_HISTORY, arr.toString()).apply()
    }

    fun loadThemeMode(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun saveThemeMode(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun loadAccentColor(context: Context): AccentColor {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACCENT_COLOR, AccentColor.EMERALD.name)
        return AccentColor.entries.firstOrNull { it.name == raw } ?: AccentColor.EMERALD
    }

    fun saveAccentColor(context: Context, accent: AccentColor) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACCENT_COLOR, accent.name).apply()
    }

    val defaultProfiles: List<AppProfile> = listOf(
        AppProfile(
            packageName = "com.grabtaxi.passenger",
            displayName = "Grab",
            rideEntryKeywords = listOf("Car", "Transport", "Book a ride", "JustGrab"),
            pickupKeywords = listOf("Pick-up", "Pickup", "Current location", "From"),
            destinationKeywords = listOf("Where to?", "Where to", "Drop-off", "Enter destination"),
            standardCarKeywords = listOf("JustGrab", "GrabCar", "Standard", "Saver", "Economy"),
            confirmKeywords = listOf("Book", "Confirm", "Next", "Choose"),
        ),
        AppProfile(
            packageName = "com.taxsee.taxsee",
            displayName = "Maxim",
            rideEntryKeywords = listOf("Car", "Ride", "Economy", "Order"),
            pickupKeywords = listOf("Pickup location", "Pick-up", "Pickup", "From"),
            destinationKeywords = listOf("Destination", "Where to", "Drop-off"),
            standardCarKeywords = listOf("Economy", "Standard", "Car", "Comfort"),
            confirmKeywords = listOf("Order", "Book", "Confirm"),
        ),
        AppProfile(
            packageName = "ee.mtakso.client",
            displayName = "Bolt",
            rideEntryKeywords = listOf("Ride", "Rides", "Where to?"),
            pickupKeywords = listOf("Your location", "Pick-up", "Pickup", "From"),
            destinationKeywords = listOf("Where to?", "Destination", "Enter destination"),
            standardCarKeywords = listOf("Bolt", "Standard", "Economy", "Saver"),
            confirmKeywords = listOf("Select", "Confirm", "Request"),
        ),
        AppProfile(
            packageName = "sinet.startup.inDriver",
            displayName = "inDrive",
            rideEntryKeywords = listOf("City", "Ride", "Intercity", "Car"),
            pickupKeywords = listOf("From", "Pick-up", "Pickup"),
            destinationKeywords = listOf("Where to", "Destination", "Drop-off"),
            standardCarKeywords = listOf("Ride", "Economy", "Standard", "City", "Recommended"),
            confirmKeywords = listOf("Find drivers", "Find a driver", "Request", "Offer", "Confirm"),
        ),
    )

    fun load(context: Context): List<AppProfile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PROFILES, null) ?: return defaultProfiles
        return try {
            val arr = JSONArray(raw)
            val savedByPkg = mutableMapOf<String, JSONObject>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                savedByPkg[obj.getString("packageName")] = obj
            }
            defaultProfiles.map { def ->
                val obj = savedByPkg[def.packageName] ?: return@map def
                def.copy(
                    enabled = obj.optBoolean("enabled", def.enabled),
                    rideEntrySelector = obj.optString("rideEntrySelector", def.rideEntrySelector),
                    pickupSelector = obj.optString("pickupSelector", def.pickupSelector),
                    destinationSelector = obj.optString("destinationSelector", def.destinationSelector),
                    priceSelector = obj.optString("priceSelector", def.priceSelector),
                    confirmSelector = obj.optString("confirmSelector", def.confirmSelector),
                )
            }
        } catch (_: Exception) {
            defaultProfiles
        }
    }

    fun save(context: Context, profiles: List<AppProfile>) {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("packageName", p.packageName)
                    put("enabled", p.enabled)
                    put("rideEntrySelector", p.rideEntrySelector)
                    put("pickupSelector", p.pickupSelector)
                    put("destinationSelector", p.destinationSelector)
                    put("priceSelector", p.priceSelector)
                    put("confirmSelector", p.confirmSelector)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES, arr.toString())
            .apply()
    }

    fun reset(context: Context): List<AppProfile> {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PROFILES)
            .apply()
        return defaultProfiles
    }
}
