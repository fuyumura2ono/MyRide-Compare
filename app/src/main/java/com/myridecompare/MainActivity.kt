package com.myridecompare

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.util.Locale

private val SuccessGreen = Color(0xFF1B873F)
private val DangerRed = Color(0xFFC62828)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AutomationController.init(this)

        setContent {
            val themeMode by AutomationController.themeMode.collectAsState()
            val accentColor by AutomationController.accentColor.collectAsState()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val accent = Color(accentColor.hex)
            val colorScheme = if (darkTheme) {
                darkColorScheme(
                    primary = accent.copy(alpha = 0.9f).let {
                        if (accentColor == AccentColor.EMERALD) Color(0xFF4ADE80)
                        else if (accentColor == AccentColor.OCEAN) Color(0xFF60A5FA)
                        else if (accentColor == AccentColor.VIOLET) Color(0xFFC4B5FD)
                        else Color(0xFFFBBF24)
                    },
                    onPrimary = Color(0xFF0E1411),
                    primaryContainer = Color(0xFF1E2A24),
                    onPrimaryContainer = Color(0xFFE6F4EC),
                    background = Color(0xFF0F1311),
                    surface = Color(0xFF171C19),
                    surfaceVariant = Color(0xFF212824),
                    onBackground = Color(0xFFECEFED),
                    onSurface = Color(0xFFECEFED),
                    onSurfaceVariant = Color(0xFF9AA6A0),
                )
            } else {
                lightColorScheme(
                    primary = accent,
                    onPrimary = Color.White,
                    primaryContainer = accent.copy(alpha = 0.12f),
                    onPrimaryContainer = accent,
                    background = Color(0xFFF5F7F6),
                    surface = Color.White,
                    surfaceVariant = Color(0xFFEDF1EE),
                    onBackground = Color(0xFF161D19),
                    onSurface = Color(0xFF161D19),
                    onSurfaceVariant = Color(0xFF5D6A62),
                )
            }

            MaterialTheme(colorScheme = colorScheme) {
                MyRideCompareApp(darkTheme = darkTheme)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AutomationController.setServiceConnected(AutomationController.isAccessibilityEnabled(this))
        // Close soft keyboard when returning from e-hailing apps after comparison finishes
        window.decorView.post { hideSoftKeyboard() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        window.decorView.post { hideSoftKeyboard() }
    }

    private fun hideSoftKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val token = currentFocus?.windowToken ?: window.decorView.windowToken
        imm.hideSoftInputFromWindow(token, 0)
        currentFocus?.clearFocus()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MyRideCompareApp(darkTheme: Boolean) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val serviceEnabled by AutomationController.serviceConnected.collectAsState()
    val runMode by AutomationController.runMode.collectAsState()
    val statusText by AutomationController.statusText.collectAsState()
    val profiles by AutomationController.profiles.collectAsState()
    val fares by AutomationController.fares.collectAsState()
    val searchHistory by AutomationController.searchHistory.collectAsState()
    val themeMode by AutomationController.themeMode.collectAsState()
    val accentColor by AutomationController.accentColor.collectAsState()

    val cs = MaterialTheme.colorScheme

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                title = {
                    Column {
                        Text(
                            "MyRide Compare",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onBackground,
                        )
                        Text(
                            statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    Surface(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            },
                        color = if (serviceEnabled) cs.primaryContainer else DangerRed.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (serviceEnabled) SuccessGreen else DangerRed)
                            )
                            Text(
                                if (serviceEnabled) "Active" else "Off",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (serviceEnabled) cs.primary else DangerRed,
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = cs.surface, tonalElevation = 0.dp) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.DirectionsCar, contentDescription = null) },
                    label = { Text("Compare") },
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings") },
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (selectedTab == 0) {
                CompareScreen(
                    serviceEnabled = serviceEnabled,
                    runMode = runMode,
                    profiles = profiles,
                    fares = fares,
                    searchHistory = searchHistory,
                    darkTheme = darkTheme,
                )
            } else {
                SettingsScreen(
                    profiles = profiles,
                    themeMode = themeMode,
                    accentColor = accentColor,
                    serviceEnabled = serviceEnabled,
                )
            }
        }
    }
}

@Composable
private fun CompareScreen(
    serviceEnabled: Boolean,
    runMode: RunMode,
    profiles: List<AppProfile>,
    fares: List<FareResult>,
    searchHistory: List<String>,
    darkTheme: Boolean,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val cardBorder = if (darkTheme) Color(0xFF2B3430) else Color(0xFFE3E8E5)

    var useCurrentGps by remember { mutableStateOf(true) }
    var pickup by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var gpsPreview by remember { mutableStateOf("") }
    var pickupSuggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var destSuggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var pickupSuppressSearch by remember { mutableStateOf(false) }
    var destSuppressSearch by remember { mutableStateOf(false) }

    LaunchedEffect(pickup, useCurrentGps) {
        if (useCurrentGps || pickupSuppressSearch) {
            pickupSuppressSearch = false
            pickupSuggestions = emptyList()
            return@LaunchedEffect
        }
        if (pickup.trim().length < 3) {
            pickupSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(350)
        pickupSuggestions = PlaceSearch.search(context, pickup)
    }

    LaunchedEffect(destination) {
        if (destSuppressSearch) {
            destSuppressSearch = false
            destSuggestions = emptyList()
            return@LaunchedEffect
        }
        if (destination.trim().length < 3) {
            destSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(350)
        destSuggestions = PlaceSearch.search(context, destination)
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            gpsPreview = resolveCurrentAddress(context)
        } else {
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
            useCurrentGps = false
        }
    }

    LaunchedEffect(useCurrentGps) {
        if (useCurrentGps) {
            val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED) {
                gpsPreview = resolveCurrentAddress(context)
            }
        }
    }

    val sortedFares = remember(fares) {
        fares.sortedWith(
            compareBy<FareResult>(
                {
                    when (it.status) {
                        FareStatus.OK -> 0
                        FareStatus.SCRAPING -> 1
                        FareStatus.PENDING -> 2
                        FareStatus.TIMEOUT -> 3
                        FareStatus.ERROR -> 4
                        FareStatus.NOT_INSTALLED -> 5
                    }
                },
                { it.priceMyr ?: Double.MAX_VALUE }
            )
        )
    }
    val cheapestPrice = sortedFares.firstOrNull { it.status == FareStatus.OK }?.priceMyr

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!serviceEnabled) {
            item {
                Surface(
                    color = if (darkTheme) Color(0xFF2D2315) else Color(0xFFFFF4E5),
                    border = BorderStroke(1.dp, if (darkTheme) Color(0xFF705226) else Color(0xFFFFCC80)),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Accessibility Service", fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                            Text(
                                "Turn on \"MyRide Compare Automator\" in Settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = cs.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, cardBorder),
                shadowElevation = if (darkTheme) 0.dp else 1.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                            Text("Current GPS Pickup", fontWeight = FontWeight.Medium, color = cs.onSurface)
                        }
                        Switch(
                            checked = useCurrentGps,
                            onCheckedChange = { checked ->
                                useCurrentGps = checked
                                if (checked) {
                                    locationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        )
                                    )
                                }
                            }
                        )
                    }

                    if (useCurrentGps) {
                        Surface(
                            color = cs.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (gpsPreview.isNotBlank()) gpsPreview else "Each app uses your current GPS location",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = pickup,
                            onValueChange = { pickup = it },
                            label = { Text("Pickup") },
                            placeholder = { Text("Search place (e.g. KL Sentral)") },
                            leadingIcon = { Icon(Icons.Default.MyLocation, null, tint = cs.primary) },
                            trailingIcon = {
                                if (pickup.isNotBlank()) {
                                    IconButton(onClick = { pickup = ""; pickupSuggestions = emptyList() }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear pickup")
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SuggestionList(
                            suggestions = pickupSuggestions,
                            border = cardBorder,
                            onSelect = { s ->
                                pickupSuppressSearch = true
                                pickup = s.searchQuery
                                pickupSuggestions = emptyList()
                            },
                        )
                    }

                    OutlinedTextField(
                        value = destination,
                        onValueChange = { destination = it },
                        label = { Text("Destination") },
                        placeholder = { Text("Search place (e.g. Mid Valley Megamall)") },
                        leadingIcon = { Icon(Icons.Default.LocationOn, null, tint = DangerRed) },
                        trailingIcon = {
                            if (destination.isNotBlank()) {
                                IconButton(onClick = { destination = ""; destSuggestions = emptyList() }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear destination")
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SuggestionList(
                        suggestions = destSuggestions,
                        border = cardBorder,
                        onSelect = { s ->
                            destSuppressSearch = true
                            destination = s.searchQuery
                            destSuggestions = emptyList()
                        },
                    )

                    if (searchHistory.isNotEmpty() && destSuggestions.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "Recent",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                            Text(
                                "Clear",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                                modifier = Modifier.clickable {
                                    AutomationController.clearSearchHistory(context)
                                },
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(searchHistory, key = { it }) { item ->
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            destSuppressSearch = true
                                            destination = item
                                            destSuggestions = emptyList()
                                        },
                                    color = cs.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.History,
                                            contentDescription = null,
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            item,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(profiles, key = { it.packageName }) { profile ->
                            val installed = remember(profile.packageName) {
                                AutomationController.isInstalled(context, profile.packageName)
                            }
                            val active = profile.enabled && installed
                            Surface(
                                color = if (active) cs.surfaceVariant else cs.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (active) SuccessGreen else cs.onSurfaceVariant.copy(alpha = 0.45f))
                                    )
                                    Text(
                                        profile.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) cs.onSurface else cs.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (runMode == RunMode.IDLE) {
                        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                                (context as? ComponentActivity)?.let { act ->
                                    imm.hideSoftInputFromWindow(act.window.decorView.windowToken, 0)
                                }
                                val err = AutomationController.startComparison(
                                    context = context,
                                    useGps = useCurrentGps,
                                    pickup = pickup,
                                    destination = destination,
                                )
                                if (err != null) Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Compare Fares", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = { AutomationController.stop(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Stop Comparison", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (sortedFares.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Fare Comparison",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onBackground,
                    )
                    Text(
                        "Tap ride to confirm",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(sortedFares, key = { _, f -> f.packageName }) { idx, fare ->
                val isCheapest = fare.status == FareStatus.OK && fare.priceMyr != null && fare.priceMyr == cheapestPrice
                val delta = if (!isCheapest && cheapestPrice != null && fare.priceMyr != null) {
                    fare.priceMyr - cheapestPrice
                } else null
                FareCard(
                    rank = if (fare.status == FareStatus.OK) idx + 1 else null,
                    fare = fare,
                    isCheapest = isCheapest,
                    priceDelta = delta,
                    cardBorder = cardBorder,
                    onClick = {
                        if (fare.status == FareStatus.OK) {
                            val err = AutomationController.startBookingFlow(context, fare)
                            if (err != null) Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                        } else if (AutomationController.isInstalled(context, fare.packageName)) {
                            context.packageManager.getLaunchIntentForPackage(fare.packageName)
                                ?.let { context.startActivity(it) }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun FareCard(
    rank: Int?,
    fare: FareResult,
    isCheapest: Boolean,
    priceDelta: Double?,
    cardBorder: Color,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val bgColor = when {
        isCheapest -> cs.primaryContainer
        fare.status == FareStatus.NOT_INSTALLED -> cs.surfaceVariant.copy(alpha = 0.5f)
        else -> cs.surface
    }
    val border = if (isCheapest) BorderStroke(1.5.dp, cs.primary) else BorderStroke(1.dp, cardBorder)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = bgColor,
        border = border,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isCheapest) cs.primary else cs.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    fare.status == FareStatus.SCRAPING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = cs.primary,
                        )
                    }
                    rank != null -> {
                        Text(
                            "#$rank",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isCheapest) cs.onPrimary else cs.onSurface,
                        )
                    }
                    else -> {
                        Icon(
                            Icons.Default.DirectionsCar,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = cs.onSurfaceVariant,
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(fare.appName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                    if (isCheapest) {
                        Surface(color = cs.primary, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                "Cheapest",
                                color = cs.onPrimary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    fare.message.ifBlank { fare.status.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                if (fare.status == FareStatus.OK && fare.priceMyr != null) {
                    Text(
                        String.format(Locale.US, "RM %.2f", fare.priceMyr),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isCheapest) cs.primary else cs.onSurface,
                    )
                    if (priceDelta != null && priceDelta > 0.01) {
                        Text(
                            String.format(Locale.US, "+RM %.2f", priceDelta),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        when (fare.status) {
                            FareStatus.SCRAPING -> "Checking"
                            FareStatus.NOT_INSTALLED -> "Missing"
                            FareStatus.TIMEOUT -> "Timeout"
                            FareStatus.ERROR -> "Error"
                            else -> "Pending"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            if (fare.status == FareStatus.OK) {
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = if (isCheapest) cs.primary else cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    profiles: List<AppProfile>,
    themeMode: ThemeMode,
    accentColor: AccentColor,
    serviceEnabled: Boolean,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val cardBorder = cs.onSurfaceVariant.copy(alpha = 0.2f)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Appearance card
        item {
            Surface(
                color = cs.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, cardBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    Text("Theme", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = mode == themeMode
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { AutomationController.setThemeMode(context, mode) },
                                color = if (selected) cs.primary else cs.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        mode.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) cs.onPrimary else cs.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    Text("Accent Color", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AccentColor.entries.forEach { accent ->
                            val selected = accent == accentColor
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { AutomationController.setAccentColor(context, accent) }
                                    .padding(vertical = 6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(accent.hex)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    accent.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) cs.onSurface else cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Apps card
        item {
            Surface(
                color = cs.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, cardBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Ride Apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    profiles.forEachIndexed { idx, profile ->
                        val installed = remember(profile.packageName) {
                            AutomationController.isInstalled(context, profile.packageName)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    profile.displayName,
                                    fontWeight = FontWeight.Medium,
                                    color = cs.onSurface,
                                )
                                Text(
                                    if (installed) "Installed" else "Not installed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (installed) SuccessGreen else cs.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = profile.enabled,
                                onCheckedChange = { enabled ->
                                    AutomationController.updateProfile(context, profile.copy(enabled = enabled))
                                }
                            )
                        }
                        if (idx < profiles.lastIndex) {
                            HorizontalDivider(color = cardBorder)
                        }
                    }
                }
            }
        }

        // Auto-Calibrate card
        item {
            Surface(
                color = cs.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, cardBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Automation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Uses built-in auto-detection for Grab, Bolt, Maxim, and inDrive. Stops safely at each app's confirm screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            val msg = AutomationController.autoCalibrate(context)
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Auto-Calibrate Apps")
                    }
                    OutlinedButton(
                        onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            if (serviceEnabled) Icons.Default.CheckCircle else Icons.Default.AccessibilityNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (serviceEnabled) "Accessibility Service Active" else "Open Accessibility Settings")
                    }
                }
            }
        }

        item {
            Text(
                "MyRide Compare v1.2.1",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SuggestionList(
    suggestions: List<PlaceSuggestion>,
    border: Color,
    onSelect: (PlaceSuggestion) -> Unit,
) {
    if (suggestions.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            suggestions.forEachIndexed { idx, s ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(s) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            s.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (s.subtitle.isNotBlank()) {
                            Text(
                                s.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    s.distanceKm?.let { km ->
                        Spacer(Modifier.width(8.dp))
                        Text(
                            String.format(Locale.US, "%.1f km", km),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary,
                        )
                    }
                }
                if (idx < suggestions.lastIndex) {
                    HorizontalDivider(color = border)
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun resolveCurrentAddress(context: Context): String {
    return try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = lm.getLastKnownLocation(LocationManager.FUSED_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            ?: return ""
        @Suppress("DEPRECATION")
        val addresses = Geocoder(context, Locale.ENGLISH).getFromLocation(loc.latitude, loc.longitude, 1)
        addresses?.firstOrNull()?.getAddressLine(0).orEmpty()
            .ifBlank { String.format(Locale.US, "%.5f, %.5f", loc.latitude, loc.longitude) }
    } catch (_: Exception) {
        ""
    }
}
