package com.myridecompare

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class RideAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastTickAtMs = 0L
    private var overlayView: LinearLayout? = null
    private var overlayLabel: TextView? = null
    private var windowManager: WindowManager? = null

    private val rmRegex = Regex("""(?:RM|MYR)\s*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
    private val perAppTimeoutMs = 30_000L
    private val tickIntervalMs = 850L
    private var lastPreConfirmClickAtMs = 0L

    private val preFareConfirmKeywords = listOf(
        "choose this pick up",
        "choose this pickup",
        "confirm this pick up",
        "confirm this pickup",
        "confirm pick up",
        "confirm pickup",
        "choose pick up",
        "choose pickup",
        "select pick up",
        "select pickup",
        "set pick up",
        "set pickup",
        "pick up here",
        "pickup here",
        "use this location",
        "use current location",
        "choose current location",
        "select current location",
        "use this pick up",
        "use this pickup",
        "choose this entrance",
        "confirm entrance",
        "confirm drop off",
        "confirm dropoff",
        "choose this drop off",
        "choose this dropoff",
    )

    private val preFareConfirmExactOnly = setOf("confirm", "continue", "next", "done")

    private fun normalizeSpaces(input: String): String =
        input.lowercase().replace('-', ' ').replace(Regex("""\s+"""), " ").trim()

    private val ignoredPriceTerms = listOf(
        "off", "voucher", "wallet", "promo", "cashback",
        "reward", "toll", "save", "discount", "delivery",
        "mart", "food", "from rm", "starting",
    )

    private val tickRunnable = object : Runnable {
        override fun run() {
            val mode = AutomationController.runMode.value
            if (mode == RunMode.IDLE) {
                removeOverlay()
                return
            }
            updateOverlay(mode)
            if (mode == RunMode.COMPARING || mode == RunMode.BOOKING_TO_CONFIRM) {
                stepAutomation()
            }
            handler.postDelayed(this, tickIntervalMs)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        AutomationController.init(this)
        AutomationController.setServiceConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val mode = AutomationController.runMode.value
        if (mode == RunMode.IDLE) {
            removeOverlay()
            return
        }
        updateOverlay(mode)
        if (mode == RunMode.INSPECTING) return

        val now = System.currentTimeMillis()
        if (now - lastTickAtMs >= 550L) {
            lastTickAtMs = now
            handler.removeCallbacks(tickRunnable)
            handler.postDelayed(tickRunnable, 200L)
        }
    }

    override fun onInterrupt() {
        removeOverlay()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        removeOverlay()
        AutomationController.setServiceConnected(false)
        super.onDestroy()
    }

    private fun stepAutomation() {
        val profile = AutomationController.activeProfile ?: return
        val now = System.currentTimeMillis()
        val mode = AutomationController.runMode.value

        if (mode == RunMode.COMPARING && now - AutomationController.appStartedAtMs > perAppTimeoutMs) {
            AutomationController.recordErrorAndAdvance(
                this,
                profile.packageName,
                FareStatus.TIMEOUT,
                "Timed out — calibrate selectors in Inspector"
            )
            return
        }

        val root = rootInActiveWindow ?: return
        val activePkg = root.packageName?.toString().orEmpty()
        if (activePkg != profile.packageName) {
            // Wait until target app renders its window
            return
        }

        val nodes = flattenTree(root)
        val stepElapsed = now - AutomationController.stepStartedAtMs

        when (AutomationController.activeStep) {
            AppStep.OPEN_RIDE_ENTRY -> {
                // Only jump straight to fare list when returning in booking mode with a verified car fare
                if (mode == RunMode.BOOKING_TO_CONFIRM && now - AutomationController.appStartedAtMs > 1200L) {
                    val confirmBtn = findPreFareConfirmButton(nodes)
                    if (confirmBtn == null) {
                        val existingFare = extractBestFare(profile, nodes, requireStrongMatch = true)
                        if (existingFare != null) {
                            handleFoundFare(profile, existingFare, nodes)
                            return
                        }
                    }
                }
                // If destination input is already visible, skip opening ride shortcut
                if (findDestinationNode(profile, nodes) != null) {
                    advanceStep(if (AutomationController.useCurrentGps) AppStep.SET_DESTINATION else AppStep.SET_PICKUP)
                    return
                }
                val entry = findBySelectorOrKeywords(nodes, profile.rideEntrySelector, profile.rideEntryKeywords, preferClickable = true)
                if (entry != null) {
                    clickNode(entry)
                    advanceStep(if (AutomationController.useCurrentGps) AppStep.SET_DESTINATION else AppStep.SET_PICKUP)
                    return
                }
                if (stepElapsed > 3500L) {
                    advanceStep(if (AutomationController.useCurrentGps) AppStep.SET_DESTINATION else AppStep.SET_PICKUP)
                }
            }

            AppStep.SET_PICKUP -> {
                if (AutomationController.useCurrentGps) {
                    advanceStep(AppStep.SET_DESTINATION)
                    return
                }
                val pickupNode = findBySelectorOrKeywords(nodes, profile.pickupSelector, profile.pickupKeywords, preferClickable = true)
                if (pickupNode != null) {
                    if (pickupNode.isEditable || pickupNode.className?.toString()?.contains("EditText") == true) {
                        setTextWithFallback(pickupNode, AutomationController.pickupText)
                        advanceStep(AppStep.PICK_PICKUP_SUGGESTION)
                    } else {
                        clickNode(pickupNode)
                        // After clicking, next tick should find editable input
                        if (stepElapsed > 2500L) {
                            val focused = findFocusedOrFirstEditable(nodes)
                            if (focused != null) {
                                setTextWithFallback(focused, AutomationController.pickupText)
                                advanceStep(AppStep.PICK_PICKUP_SUGGESTION)
                            }
                        }
                    }
                    return
                }
                if (stepElapsed > 3500L) {
                    advanceStep(AppStep.SET_DESTINATION)
                }
            }

            AppStep.PICK_PICKUP_SUGGESTION -> {
                if (stepElapsed < 1100L) return
                val suggestion = findFirstAutocompleteSuggestion(nodes, AutomationController.pickupText, allowTopFallback = stepElapsed > 2400L)
                if (suggestion != null) {
                    clickNode(suggestion)
                    advanceStep(AppStep.SET_DESTINATION)
                } else if (stepElapsed > 4200L) {
                    advanceStep(AppStep.SET_DESTINATION)
                }
            }

            AppStep.SET_DESTINATION -> {
                val destNode = findDestinationNode(profile, nodes)
                if (destNode != null) {
                    if (destNode.isEditable || destNode.className?.toString()?.contains("EditText") == true) {
                        setTextWithFallback(destNode, AutomationController.destinationText)
                        advanceStep(AppStep.PICK_DEST_SUGGESTION)
                    } else {
                        clickNode(destNode)
                        if (stepElapsed > 1800L) {
                            val editable = findDestinationEditableFallback(nodes)
                            if (editable != null) {
                                setTextWithFallback(editable, AutomationController.destinationText)
                                advanceStep(AppStep.PICK_DEST_SUGGESTION)
                            }
                        }
                    }
                    return
                }
                // Fallback: when 2+ EditTexts are visible (Route screen), destination is the bottom-most one
                if (stepElapsed > 1400L) {
                    val editable = findDestinationEditableFallback(nodes)
                    if (editable != null) {
                        setTextWithFallback(editable, AutomationController.destinationText)
                        advanceStep(AppStep.PICK_DEST_SUGGESTION)
                    }
                }
            }

            AppStep.PICK_DEST_SUGGESTION -> {
                if (stepElapsed < 1100L) return
                val suggestion = findFirstAutocompleteSuggestion(nodes, AutomationController.destinationText, allowTopFallback = stepElapsed > 2400L)
                if (suggestion != null) {
                    clickNode(suggestion)
                    advanceStep(AppStep.WAIT_FOR_PRICE)
                } else if (findPreFareConfirmButton(nodes) != null) {
                    advanceStep(AppStep.WAIT_FOR_PRICE)
                } else if (stepElapsed > 5000L) {
                    advanceStep(AppStep.WAIT_FOR_PRICE)
                }
            }

            AppStep.WAIT_FOR_PRICE -> {
                // If real standard-car fares are already visible on screen, read them immediately
                // (prevents clicking map pin arrows or confirm buttons that bounce back!)
                if (stepElapsed >= 900L) {
                    val strongFare = extractBestFare(profile, nodes, requireStrongMatch = true)
                    if (strongFare != null) {
                        handleFoundFare(profile, strongFare, nodes)
                        return
                    }
                }

                // Otherwise complete pickup/entrance/route confirmation buttons (e.g. Grab "Choose This Pickup", Bolt "Confirm")
                val confirmBtn = findPreFareConfirmButton(nodes)
                if (confirmBtn != null) {
                    if (now - lastPreConfirmClickAtMs > 1200L) {
                        clickNode(confirmBtn)
                        lastPreConfirmClickAtMs = now
                        AutomationController.stepStartedAtMs = now
                    }
                    return
                }

                // Fallback for apps without matching car-tier text labels after waiting 6s
                if (stepElapsed >= 6000L) {
                    val fallbackFare = extractBestFare(profile, nodes, requireStrongMatch = false)
                    if (fallbackFare != null) {
                        handleFoundFare(profile, fallbackFare, nodes)
                    }
                }
            }

            AppStep.SELECT_OPTION_AND_STOP -> {
                // Booking mode stops safely at the confirm screen — never auto-tap final Book button
                AutomationController.finishRun(this, "Ready to confirm manually in ${profile.displayName}")
            }
        }
    }

    private fun handleFoundFare(
        profile: AppProfile,
        fare: FareCandidate,
        nodes: List<AccessibilityNodeInfo>,
    ) {
        if (AutomationController.runMode.value == RunMode.BOOKING_TO_CONFIRM) {
            val targetLabel = AutomationController.bookingTargetLabel.ifBlank { fare.label }
            val optionNode = if (targetLabel.isNotBlank()) {
                findBySelectorOrKeywords(nodes, "", listOf(targetLabel), preferClickable = false)
            } else null
            // Tap the ride card to highlight it, then leave the user on the confirm screen
            clickNode(optionNode ?: fare.node)
            removeOverlay()
            AutomationController.finishRun(this, "Stopped at ${profile.displayName} confirm screen")
            return
        }

        AutomationController.recordFareAndAdvance(
            context = this,
            packageName = profile.packageName,
            priceMyr = fare.price,
            rawText = fare.rawText,
            rideLabel = fare.label.ifBlank { "Standard" },
        )
    }

    private fun advanceStep(next: AppStep) {
        AutomationController.activeStep = next
        AutomationController.stepStartedAtMs = System.currentTimeMillis()
    }

    private data class FareCandidate(
        val price: Double,
        val rawText: String,
        val label: String,
        val node: AccessibilityNodeInfo,
        val score: Int,
    )

    private fun findPreFareConfirmButton(nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        val screenHeight = resources.displayMetrics.heightPixels
        val matches = nodes.mapNotNull { node ->
            val viewId = node.viewIdResourceName.orEmpty().lowercase()
            // Never tap map pin bubbles / arrows (e.g. Grab pin_info_redesign_iv_arrow D="Next")
            if (viewId.contains("pin_info") || viewId.contains("iv_arrow") || viewId.contains("marker")) {
                return@mapNotNull null
            }
            val visibleText = node.text?.toString().orEmpty().trim()
            val desc = node.contentDescription?.toString().orEmpty().trim()
            val raw = visibleText.ifBlank { desc }
            if (raw.isBlank() || raw.length > 48) return@mapNotNull null
            if (node.isEditable || rmRegex.containsMatchIn(raw)) return@mapNotNull null

            val norm = normalizeSpaces(raw)
            val isExactShortWord = norm in preFareConfirmExactOnly && visibleText.isNotBlank()
            val isPhraseMatch = preFareConfirmKeywords.any { kw -> norm.contains(kw) }
            if (!isExactShortWord && !isPhraseMatch) return@mapNotNull null

            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() <= 0 || rect.height() <= 0) return@mapNotNull null

            // Prefer actual clickable CTA buttons near the bottom of the screen over header titles
            val isButton = node.className?.toString()?.contains("Button", ignoreCase = true) == true
            val clickable = hasClickableAncestor(node, maxDepth = 5)
            val isBottomArea = rect.centerY() > screenHeight * 0.45
            if (!clickable && !isButton && !isBottomArea) return@mapNotNull null

            val score = (if (isButton) 40 else 0) +
                (if (clickable) 30 else 0) +
                (if (isBottomArea) 20 else 0)
            Triple(node, score, rect.centerY())
        }
        if (matches.isEmpty()) return null
        val bestScore = matches.maxOf { it.second }
        return matches
            .filter { it.second == bestScore }
            .maxByOrNull { it.third }
            ?.first
    }

    private fun extractBestFare(
        profile: AppProfile,
        nodes: List<AccessibilityNodeInfo>,
        requireStrongMatch: Boolean = true,
    ): FareCandidate? {
        val labelNodes = nodes.filter { node ->
            val combined = "${node.text ?: ""} ${node.contentDescription ?: ""}"
            combined.isNotBlank() && profile.standardCarKeywords.any { kw -> combined.contains(kw, ignoreCase = true) }
        }

        val candidates = mutableListOf<FareCandidate>()

        for (node in nodes) {
            val viewId = node.viewIdResourceName.orEmpty()
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            val rawCombined = "$text $desc".trim()
            if (rawCombined.isBlank()) continue
            // Strip invisible bidi/format chars (e.g. Maxim uses "RM\u200E19") and NBSP
            val combined = rawCombined.replace(Regex("""[\u200E\u200F\u202A-\u202E\uFEFF\u00A0]"""), " ")

            val matchesCalibrated = (profile.priceSelector.isNotBlank() &&
                (viewId == profile.priceSelector || viewId.endsWith("/${profile.priceSelector}"))) ||
                viewId.endsWith("/tvPriceTitle") || viewId.endsWith(":id/tvPriceTitle") ||
                viewId.endsWith("/selected_tariff_price") || viewId.endsWith(":id/selected_tariff_price")

            val match = rmRegex.find(combined) ?: continue
            val price = match.groupValues[1].replace(",", "").toDoubleOrNull() ?: continue
            if (price < 3.0 || price > 300.0) continue

            // Ignore obvious promo/voucher/wallet/teaser lines
            if (ignoredPriceTerms.any { term -> combined.contains(term, ignoreCase = true) }) continue

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val nearbyLabel = labelNodes.firstOrNull { ln ->
                val lr = Rect()
                ln.getBoundsInScreen(lr)
                abs(lr.centerY() - rect.centerY()) < 160
            }

            val labelText = nearbyLabel?.let {
                it.text?.toString()?.ifBlank { it.contentDescription?.toString().orEmpty() }.orEmpty()
            }.orEmpty()

            val score = (if (matchesCalibrated) 100 else 0) + (if (nearbyLabel != null) 40 else 0)
            if (requireStrongMatch && score < 40) continue
            candidates.add(FareCandidate(price, match.value, labelText, node, score))
        }

        if (candidates.isEmpty()) return null
        // Prefer calibrated/standard-car matched fares, then lowest price
        val maxScore = candidates.maxOf { it.score }
        return candidates
            .filter { it.score == maxScore }
            .minByOrNull { it.price }
    }

    private fun findDestinationNode(profile: AppProfile, nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        // Explicit calibrated selector always wins
        if (profile.destinationSelector.isNotBlank()) {
            val calibrated = findBySelectorOrKeywords(nodes, profile.destinationSelector, emptyList(), preferClickable = true)
            if (calibrated != null) return calibrated
        }
        // On inDrive's route sheet, #autocomplete_destination_field is the exact destination EditText
        val inDriveDest = nodes.firstOrNull {
            val id = it.viewIdResourceName.orEmpty().lowercase()
            id.endsWith("/autocomplete_destination_field") || id.endsWith(":id/autocomplete_destination_field")
        }
        if (inDriveDest != null) return inDriveDest

        // On Maxim's main screen, #rpvTo wraps #cvPointButton (its parent is the card background!)
        val maximDest = nodes.firstOrNull {
            val id = it.viewIdResourceName.orEmpty().lowercase()
            id.endsWith("/rpvto") || id.endsWith(":id/rpvto")
        }
        if (maximDest != null) {
            val mr = Rect()
            maximDest.getBoundsInScreen(mr)
            val innerBtn = nodes.firstOrNull { n ->
                val id = n.viewIdResourceName.orEmpty().lowercase()
                (id.endsWith("/cvpointbutton") || id.endsWith(":id/cvpointbutton")) &&
                    n.isClickable &&
                    run {
                        val nr = Rect()
                        n.getBoundsInScreen(nr)
                        nr.centerY() in mr.top..mr.bottom
                    }
            }
            return innerBtn ?: maximDest
        }

        // On Bolt's Route screen, #secondaryInput is the destination container — grab its EditText directly
        val boltSecondary = nodes.firstOrNull {
            val id = it.viewIdResourceName.orEmpty().lowercase()
            id.endsWith("/secondaryinput") || id.endsWith(":id/secondaryinput")
        }
        if (boltSecondary != null) {
            val br = Rect()
            boltSecondary.getBoundsInScreen(br)
            val innerEdit = nodes.firstOrNull { n ->
                (n.isEditable || n.className?.toString()?.contains("EditText") == true) &&
                    run {
                        val nr = Rect()
                        n.getBoundsInScreen(nr)
                        nr.centerY() in br.top..br.bottom
                    }
            }
            return innerEdit ?: boltSecondary
        }

        // Exclude action icons and map attributions (e.g. "Swap pickup and destination", "OpenStreetMap contributors")
        val inputCandidates = nodes.filter { n ->
            val cls = n.className?.toString().orEmpty()
            val id = n.viewIdResourceName.orEmpty().lowercase()
            val desc = n.contentDescription?.toString().orEmpty().lowercase()
            val text = n.text?.toString().orEmpty().lowercase()
            !cls.contains("ImageView") &&
                !id.contains("sidebutton") &&
                !id.contains("swap") &&
                !id.contains("clear") &&
                !id.contains("attribution") &&
                !desc.contains("swap") &&
                !desc.contains("add stop") &&
                !desc.contains("clear") &&
                !text.contains("openstreetmap") &&
                !text.contains("contributors")
        }
        return findBySelectorOrKeywords(
            inputCandidates,
            "",
            profile.destinationKeywords,
            preferClickable = true,
        )
    }

    private fun findDestinationEditableFallback(nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        val screenHeight = resources.displayMetrics.heightPixels
        val topEditables = nodes.mapNotNull { node ->
            val isEdit = node.isEditable || node.className?.toString()?.contains("EditText") == true
            if (!isEdit) return@mapNotNull null
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.height() > 0 && r.centerY() < screenHeight * 0.55) node to r.centerY() else null
        }
        // If both pickup & destination EditTexts are visible, pick the bottom-most (destination)
        if (topEditables.size >= 2) {
            return topEditables.maxByOrNull { it.second }?.first
        }
        return topEditables.firstOrNull()?.first ?: findFocusedOrFirstEditable(nodes)
    }

    private fun findBySelectorOrKeywords(
        nodes: List<AccessibilityNodeInfo>,
        selector: String,
        keywords: List<String>,
        preferClickable: Boolean,
    ): AccessibilityNodeInfo? {
        if (selector.isNotBlank()) {
            val byId = nodes.firstOrNull {
                val id = it.viewIdResourceName.orEmpty()
                id.isNotBlank() && (id == selector || id.endsWith("/$selector"))
            }
            if (byId != null) return byId
            val byText = nodes.firstOrNull {
                it.text?.toString()?.equals(selector, ignoreCase = true) == true ||
                    it.contentDescription?.toString()?.equals(selector, ignoreCase = true) == true
            }
            if (byText != null) return byText
        }

        val matches = nodes.filter { node ->
            val combined = "${node.text ?: ""} ${node.contentDescription ?: ""} ${node.hintText ?: ""}"
            combined.isNotBlank() && keywords.any { kw -> combined.contains(kw, ignoreCase = true) }
        }
        if (matches.isEmpty()) return null
        return if (preferClickable) {
            matches.firstOrNull { it.isClickable || it.isEditable } ?: matches.first()
        } else {
            matches.first()
        }
    }

    private fun findFocusedOrFirstEditable(nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        return nodes.firstOrNull { it.isEditable && it.isFocused }
            ?: nodes.firstOrNull { it.isEditable }
            ?: nodes.firstOrNull { it.className?.toString()?.contains("EditText") == true }
    }

    private fun hasClickableAncestor(node: AccessibilityNodeInfo, maxDepth: Int = 5): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth <= maxDepth) {
            if (current.isClickable) return true
            current = current.parent
            depth++
        }
        return false
    }

    private val distanceRegex = Regex("""\b([0-9]+(?:\.[0-9]+)?)\s*(km|m)\b""", RegexOption.IGNORE_CASE)

    private fun parseDistanceKm(text: String): Double? {
        val m = distanceRegex.find(text) ?: return null
        val value = m.groupValues[1].toDoubleOrNull() ?: return null
        return if (m.groupValues[2].equals("m", ignoreCase = true)) value / 1000.0 else value
    }

    private fun compactAlphaNum(input: String): String =
        input.lowercase().replace(Regex("""[^a-z0-9]"""), "")

    private fun findFirstAutocompleteSuggestion(
        nodes: List<AccessibilityNodeInfo>,
        query: String,
        allowTopFallback: Boolean = false,
    ): AccessibilityNodeInfo? {
        val screenHeight = resources.displayMetrics.heightPixels
        val qNorm = normalizeSpaces(query)
        val qCompact = compactAlphaNum(query)
        val tokens = qNorm.split(" ").filter { it.length >= 2 }
        val prefixes = tokens.filter { it.length >= 3 }.map { it.take(3) }

        // Put suggestion cutoff below the bottom-most visible editable search bar (min 360px)
        val editBottom = nodes
            .filter { it.isEditable || it.className?.toString()?.contains("EditText") == true }
            .mapNotNull {
                val r = Rect()
                it.getBoundsInScreen(r)
                if (r.height() > 0 && r.bottom < screenHeight * 0.55) r.bottom else null
            }
            .maxOrNull() ?: 360
        val minY = maxOf(340, editBottom + 8)
        val maxY = (screenHeight * 0.78).toInt()

        val uiNoise = listOf(
            "saved", "recent", "search results", "suggested",
            "add home", "add work", "add place", "clear",
            "cancel", "back", "map", "choose on map", "select on map", "pin on map",
            "current location", "use current", "edit", "skip",
        )

        // Pre-index nodes that show a distance label (e.g. "8.4 km", "650 m") for row-level lookup
        val distanceNodes = nodes.mapNotNull { n ->
            val raw = "${n.text ?: ""} ${n.contentDescription ?: ""}".trim()
            val km = parseDistanceKm(raw) ?: return@mapNotNull null
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.centerY() >= minY && r.centerY() <= maxY) r.centerY() to km else null
        }

        data class Candidate(
            val node: AccessibilityNodeInfo,
            val score: Int,
            val distanceKm: Double,
            val topY: Int,
        )

        val candidates = mutableListOf<Candidate>()
        for (node in nodes) {
            if (node.isEditable || node.className?.toString()?.contains("EditText") == true) continue
            val text = "${node.text ?: ""} ${node.contentDescription ?: ""}".trim()
            if (text.length < 4 || text.length > 160) continue
            val lower = text.lowercase()
            val normText = normalizeSpaces(text)
            if (normText == qNorm) continue
            if (uiNoise.any { lower == it || lower.startsWith("$it ") }) continue
            if (preFareConfirmKeywords.any { normText.contains(it) }) continue

            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() <= 0 || rect.height() <= 0) continue
            if (rect.centerY() < minY || rect.centerY() > maxY) continue

            val clickable = hasClickableAncestor(node, maxDepth = 5)
            val compactText = compactAlphaNum(text)

            // Match score: handles exact, missing spaces ("midvalle"), partial words, and typos
            val matchedTokens = tokens.count { normText.contains(it) }
            val compactContained = qCompact.length >= 4 && compactText.contains(qCompact)
            val prefixMatch = prefixes.any { normText.contains(it) }

            val textScore = when {
                compactText == qCompact -> 150
                normText.startsWith(qNorm) || compactText.startsWith(qCompact) -> 120
                compactContained -> 95
                tokens.isNotEmpty() && matchedTokens == tokens.size -> 90
                matchedTokens > 0 -> 40 + (matchedTokens * 40 / tokens.size)
                prefixMatch -> 25
                else -> 0
            }

            // Look up distance on this node or same row (±120px)
            val distKm = parseDistanceKm(text)
                ?: distanceNodes.firstOrNull { (dy, _) -> kotlin.math.abs(dy - rect.centerY()) < 120 }?.second
                ?: Double.MAX_VALUE

            val distAdjust = when {
                distKm == Double.MAX_VALUE -> 0
                distKm <= 30.0 -> 40
                distKm <= 80.0 -> 10
                distKm <= 120.0 -> -25
                else -> -120 // Strongly penalize far-away cities (e.g. Johor Bahru from KL)
            }

            val totalScore = (if (clickable) 20 else 0) + textScore + distAdjust
            if (textScore >= 25 || (allowTopFallback && clickable)) {
                candidates.add(Candidate(node, totalScore, distKm, rect.top))
            }
        }

        if (candidates.isEmpty()) return null
        // Highest score first; ties broken by nearest distance, then topmost row
        return candidates
            .sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.distanceKm }.thenBy { it.topY })
            .first()
            .node
    }

    private fun setTextWithFallback(node: AccessibilityNodeInfo, text: String) {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!ok) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("location", text))
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }

    private fun clickNode(node: AccessibilityNodeInfo) {
        var target: AccessibilityNodeInfo? = node
        var depth = 0
        while (target != null && depth < 6) {
            if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return
            }
            target = target.parent
            depth++
        }
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() > 0 && rect.height() > 0) {
            val path = Path().apply { moveTo(rect.exactCenterX(), rect.exactCenterY()) }
            val stroke = GestureDescription.StrokeDescription(path, 0, 60)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        }
    }

    private fun flattenTree(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(128)
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var guard = 0
        while (stack.isNotEmpty() && guard < 600) {
            guard++
            val current = stack.removeLast()
            if (!current.isVisibleToUser) continue
            result.add(current)
            for (i in current.childCount - 1 downTo 0) {
                current.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return result
    }

    private fun captureCurrentScreenNodes() {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString().orEmpty()
        val rawNodes = flattenTree(root)
        val captured = rawNodes.mapIndexedNotNull { idx, node ->
            val text = node.text?.toString().orEmpty().trim()
            val desc = node.contentDescription?.toString().orEmpty().trim()
            val viewId = node.viewIdResourceName.orEmpty().trim()
            if (text.isBlank() && desc.isBlank() && viewId.isBlank()) return@mapIndexedNotNull null
            val rect = Rect()
            node.getBoundsInScreen(rect)
            CapturedNode(
                id = idx,
                text = text,
                contentDescription = desc,
                viewId = viewId,
                className = node.className?.toString()?.substringAfterLast('.').orEmpty(),
                isClickable = node.isClickable,
                isEditable = node.isEditable,
                bounds = rect,
            )
        }
        removeOverlay()
        AutomationController.saveCapturedNodes(this, pkg, captured)
    }

    private fun updateOverlay(mode: RunMode) {
        val wm = windowManager ?: return
        if (overlayView == null) {
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(8), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E61A1C1E"))
                    cornerRadius = dp(24).toFloat()
                }
            }
            val label = TextView(this).apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, 0, dp(8), 0)
            }
            container.addView(label)

            if (mode == RunMode.INSPECTING) {
                val captureBtn = makeOverlayButton("Capture", "#1B873F") {
                    captureCurrentScreenNodes()
                }
                container.addView(captureBtn)
            }

            val stopBtn = makeOverlayButton(if (mode == RunMode.INSPECTING) "Cancel" else "Stop", "#C62828") {
                removeOverlay()
                AutomationController.stop(this)
            }
            container.addView(stopBtn)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = dp(12)
                y = dp(48)
            }

            overlayView = container
            overlayLabel = label
            try {
                wm.addView(container, params)
            } catch (_: Exception) {
                overlayView = null
                overlayLabel = null
            }
        }
        overlayLabel?.text = AutomationController.statusText.value
    }

    private fun makeOverlayButton(label: String, bgHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            isAllCaps = false
            setPadding(dp(10), dp(4), dp(10), dp(4))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(16).toFloat()
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(6) }
            layoutParams = lp
            setOnClickListener { onClick() }
        }
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        try {
            windowManager?.removeView(view)
        } catch (_: Exception) {
        }
        overlayView = null
        overlayLabel = null
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
