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
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

private val Emerald = Color(0xFF006B3F)
private val EmeraldSoft = Color(0xFFE7F5EE)
private val EmeraldBright = Color(0xFF1B873F)
private val AppBg = Color(0xFFF5F7F6)
private val SlateText = Color(0xFF161D19)
private val MutedText = Color(0xFF5D6A62)
private val Danger = Color(0xFFC62828)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AutomationController.init(this)

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Emerald,
                    onPrimary = Color.White,
                    primaryContainer = EmeraldSoft,
                    onPrimaryContainer = Emerald,
                    secondary = Color(0xFF476054),
                    background = AppBg,
                    surface = Color.White,
                    surfaceVariant = Color(0xFFEDF1EE),
                    onBackground = SlateText,
                    onSurface = SlateText,
                    onSurfaceVariant = MutedText,
                )
            ) {
                MyRideCompareApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AutomationController.setServiceConnected(AutomationController.isAccessibilityEnabled(this))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MyRideCompareApp() {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val serviceEnabled by AutomationController.serviceConnected.collectAsState()
    val runMode by AutomationController.runMode.collectAsState()
    val statusText by AutomationController.statusText.collectAsState()
    val profiles by AutomationController.profiles.collectAsState()
    val fares by AutomationController.fares.collectAsState()
    val capturedNodes by AutomationController.capturedNodes.collectAsState()
    val lastInspectedPkg by AutomationController.lastInspectedPackage.collectAsState()

    LaunchedEffect(capturedNodes) {
        if (capturedNodes.isNotEmpty()) {
            selectedTab = 1
        }
    }

    Scaffold(
        containerColor = AppBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppBg),
                title = {
                    Column {
                        Text(
                            "MyRide Compare",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = SlateText,
                        )
                        Text(
                            statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedText,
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
                        color = if (serviceEnabled) EmeraldSoft else Color(0xFFFFEBEE),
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
                                    .background(if (serviceEnabled) EmeraldBright else Danger)
                            )
                            Text(
                                if (serviceEnabled) "Active" else "Off",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (serviceEnabled) Emerald else Danger,
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.DirectionsCar, contentDescription = null) },
                    label = { Text("Compare") },
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                    label = { Text("Calibrate") },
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
                )
            } else {
                CalibrateScreen(
                    profiles = profiles,
                    capturedNodes = capturedNodes,
                    lastInspectedPkg = lastInspectedPkg,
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
) {
    val context = LocalContext.current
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
                    color = Color(0xFFFFF4E5),
                    border = BorderStroke(1.dp, Color(0xFFFFCC80)),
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
                            Text("Enable Accessibility Service", fontWeight = FontWeight.SemiBold, color = SlateText)
                            Text(
                                "Turn on \"MyRide Compare Automator\" in Settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedText,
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

        // Route input card
        item {
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0xFFE3E8E5)),
                shadowElevation = 1.dp,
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
                            Icon(Icons.Default.MyLocation, contentDescription = null, tint = Emerald, modifier = Modifier.size(18.dp))
                            Text("Current GPS Pickup", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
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
                            color = EmeraldSoft.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (gpsPreview.isNotBlank()) gpsPreview else "Each app uses your current GPS location",
                                style = MaterialTheme.typography.bodySmall,
                                color = Emerald,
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
                            leadingIcon = { Icon(Icons.Default.MyLocation, null, tint = Emerald) },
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
                        leadingIcon = { Icon(Icons.Default.LocationOn, null, tint = Danger) },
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
                        onSelect = { s ->
                            destSuppressSearch = true
                            destination = s.searchQuery
                            destSuggestions = emptyList()
                        },
                    )

                    // Compact app status pills
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(profiles, key = { it.packageName }) { profile ->
                            val installed = remember(profile.packageName) {
                                AutomationController.isInstalled(context, profile.packageName)
                            }
                            val active = profile.enabled && installed
                            Surface(
                                color = if (active) Color(0xFFF0F4F1) else Color(0xFFF7F7F7),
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
                                            .background(if (active) EmeraldBright else Color(0xFFB0B8B3))
                                    )
                                    Text(
                                        profile.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) SlateText else MutedText,
                                    )
                                }
                            }
                        }
                    }

                    if (runMode == RunMode.IDLE) {
                        Button(
                            onClick = {
                                val err = AutomationController.startComparison(
                                    context = context,
                                    useGps = useCurrentGps,
                                    pickup = pickup,
                                    destination = destination,
                                )
                                if (err != null) {
                                    Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                }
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
                            colors = ButtonDefaults.buttonColors(containerColor = Danger),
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
                        color = SlateText,
                    )
                    Text(
                        "Tap ride to confirm",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedText,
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
    onClick: () -> Unit,
) {
    val bgColor = when {
        isCheapest -> EmeraldSoft
        fare.status == FareStatus.NOT_INSTALLED -> Color(0xFFF1F2F1)
        else -> Color.White
    }
    val border = if (isCheapest) {
        BorderStroke(1.5.dp, EmeraldBright)
    } else {
        BorderStroke(1.dp, Color(0xFFE3E8E5))
    }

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
                    .background(if (isCheapest) EmeraldBright else Color(0xFFEDF1EE)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    fare.status == FareStatus.SCRAPING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Emerald,
                        )
                    }
                    rank != null -> {
                        Text(
                            "#$rank",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isCheapest) Color.White else SlateText,
                        )
                    }
                    else -> {
                        Icon(
                            Icons.Default.DirectionsCar,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MutedText,
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(fare.appName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = SlateText)
                    if (isCheapest) {
                        Surface(color = EmeraldBright, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                "Cheapest",
                                color = Color.White,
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
                    color = MutedText,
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
                        color = if (isCheapest) Emerald else SlateText,
                    )
                    if (priceDelta != null && priceDelta > 0.01) {
                        Text(
                            String.format(Locale.US, "+RM %.2f", priceDelta),
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedText,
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
                        color = MutedText,
                    )
                }
            }

            if (fare.status == FareStatus.OK) {
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = if (isCheapest) Emerald else MutedText,
                )
            }
        }
    }
}

@Composable
private fun CalibrateScreen(
    profiles: List<AppProfile>,
    capturedNodes: List<CapturedNode>,
    lastInspectedPkg: String,
) {
    val context = LocalContext.current
    var editingNode by remember { mutableStateOf<CapturedNode?>(null) }
    var editingProfile by remember { mutableStateOf<AppProfile?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Selector Calibration", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Override selectors if an app updates its layout.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                    )
                }
                TextButton(onClick = {
                    AutomationController.resetProfiles(context)
                    Toast.makeText(context, "Selectors reset to defaults", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Reset")
                }
            }
        }

        items(profiles, key = { it.packageName }) { profile ->
            val installed = remember(profile.packageName) {
                AutomationController.isInstalled(context, profile.packageName)
            }
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFE3E8E5)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${profile.displayName}${if (!installed) " (Not installed)" else ""}",
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                profile.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedText,
                            )
                        }
                        Switch(
                            checked = profile.enabled,
                            onCheckedChange = { enabled ->
                                AutomationController.updateProfile(context, profile.copy(enabled = enabled))
                            }
                        )
                    }

                    val overrides = listOfNotNull(
                        profile.rideEntrySelector.takeIf { it.isNotBlank() }?.let { "Entry: $it" },
                        profile.pickupSelector.takeIf { it.isNotBlank() }?.let { "Pickup: $it" },
                        profile.destinationSelector.takeIf { it.isNotBlank() }?.let { "Dest: $it" },
                        profile.priceSelector.takeIf { it.isNotBlank() }?.let { "Price: $it" },
                        profile.confirmSelector.takeIf { it.isNotBlank() }?.let { "Confirm: $it" },
                    )
                    Text(
                        if (overrides.isEmpty()) "Using built-in selectors"
                        else overrides.joinToString(" | "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = installed,
                            shape = RoundedCornerShape(12.dp),
                            onClick = {
                                val err = AutomationController.startInspectorForApp(context, profile.packageName)
                                if (err != null) Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        ) {
                            Icon(Icons.Default.BugReport, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Inspect Screen")
                        }
                        TextButton(onClick = { editingProfile = profile }) {
                            Text("Edit")
                        }
                    }
                }
            }
        }

        if (capturedNodes.isNotEmpty()) {
            val targetApp = profiles.firstOrNull { it.packageName == lastInspectedPkg }
            item {
                Text(
                    "Captured Nodes (${targetApp?.displayName ?: lastInspectedPkg}) — tap to bind",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            items(capturedNodes, key = { it.id }) { node ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { editingNode = node },
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFE3E8E5)),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(node.displaySummary, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${node.className}${if (node.isClickable) " • clickable" else ""}${if (node.isEditable) " • editable" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedText,
                        )
                    }
                }
            }
        }
    }

    editingNode?.let { node ->
        val profile = profiles.firstOrNull { it.packageName == lastInspectedPkg }
        if (profile != null) {
            AlertDialog(
                onDismissRequest = { editingNode = null },
                title = { Text("Bind selector to ${profile.displayName}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Selector: ${node.bestSelector}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        listOf("Ride Entry", "Pickup", "Destination", "Price", "Confirm").forEach { role ->
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    val updated = when (role) {
                                        "Ride Entry" -> profile.copy(rideEntrySelector = node.bestSelector)
                                        "Pickup" -> profile.copy(pickupSelector = node.bestSelector)
                                        "Destination" -> profile.copy(destinationSelector = node.bestSelector)
                                        "Price" -> profile.copy(priceSelector = node.bestSelector)
                                        else -> profile.copy(confirmSelector = node.bestSelector)
                                    }
                                    AutomationController.updateProfile(context, updated)
                                    Toast.makeText(context, "Saved $role selector", Toast.LENGTH_SHORT).show()
                                    editingNode = null
                                }
                            ) {
                                Text("Set as $role")
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { editingNode = null }) { Text("Close") }
                }
            )
        }
    }

    editingProfile?.let { profile ->
        var rideEntry by remember(profile) { mutableStateOf(profile.rideEntrySelector) }
        var pickupSel by remember(profile) { mutableStateOf(profile.pickupSelector) }
        var destSel by remember(profile) { mutableStateOf(profile.destinationSelector) }
        var priceSel by remember(profile) { mutableStateOf(profile.priceSelector) }
        var confirmSel by remember(profile) { mutableStateOf(profile.confirmSelector) }

        AlertDialog(
            onDismissRequest = { editingProfile = null },
            title = { Text("Edit ${profile.displayName} Selectors") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = rideEntry, onValueChange = { rideEntry = it }, label = { Text("Ride Entry ID/Text") }, singleLine = true)
                    OutlinedTextField(value = pickupSel, onValueChange = { pickupSel = it }, label = { Text("Pickup ID/Text") }, singleLine = true)
                    OutlinedTextField(value = destSel, onValueChange = { destSel = it }, label = { Text("Destination ID/Text") }, singleLine = true)
                    OutlinedTextField(value = priceSel, onValueChange = { priceSel = it }, label = { Text("Price ID") }, singleLine = true)
                    OutlinedTextField(value = confirmSel, onValueChange = { confirmSel = it }, label = { Text("Confirm ID/Text") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    AutomationController.updateProfile(
                        context,
                        profile.copy(
                            rideEntrySelector = rideEntry.trim(),
                            pickupSelector = pickupSel.trim(),
                            destinationSelector = destSel.trim(),
                            priceSelector = priceSel.trim(),
                            confirmSelector = confirmSel.trim(),
                        )
                    )
                    editingProfile = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingProfile = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SuggestionList(
    suggestions: List<PlaceSuggestion>,
    onSelect: (PlaceSuggestion) -> Unit,
) {
    if (suggestions.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFF9FBFA),
        border = BorderStroke(1.dp, Color(0xFFE3E8E5)),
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
                            color = SlateText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (s.subtitle.isNotBlank()) {
                            Text(
                                s.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedText,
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
                            color = Emerald,
                        )
                    }
                }
                if (idx < suggestions.lastIndex) {
                    HorizontalDivider(color = Color(0xFFE8ECE9))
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
