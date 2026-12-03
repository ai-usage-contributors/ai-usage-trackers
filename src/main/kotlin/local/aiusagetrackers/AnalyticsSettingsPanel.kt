package local.aiusagetrackers


import com.intellij.icons.AllIcons
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.event.HierarchyEvent
import java.time.Instant
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

private const val LAST_REQUEST = "Last request"
private const val PERCENTAGE_LABEL = "Percentage label"
private const val RESET_LABEL = "Reset label"
private const val QUOTA_LABEL_HELP = "Text beside this quota value. Leave blank to hide its status-bar label."
private const val REQUEST_FIVE_HOUR_SHARE_HELP = "Show the request's approximate share of the five-hour token budget."

/** Reads cached snapshots only; sample states never start collection. */
class AnalyticsSettingsPanel(private val snapshot: () -> UsageSnapshot) : SettingsForm(),
    AutoCloseable {
    private data class ScopeChoice(val id: String, val label: String) {
        override fun toString(): String = label
    }

    private class LabelField(defaultLabel: String) : JTextField(defaultLabel) {
        private var legacyLabel: String? = null
        val savedLabel: String get() = legacyLabel ?: text.trim()
        val savedStyle: String get() = if (legacyLabel != null) HIDDEN_LABEL_STYLE else ""

        fun load(label: String, style: String) {
            legacyLabel = label.takeIf { it.isNotBlank() && StatusValueStyle.forDisplay(style).hideLabel }
            text = if (legacyLabel == null) label else ""
        }

        fun textEntered() {
            if (text.isNotBlank()) legacyLabel = null
        }
    }

    private var updating = false
    val isUpdating: Boolean get() = updating
    private var closed = false
    val planProfile = JComboBox(QuotaPlanProfile.entries.toTypedArray()).apply { renderer = providerChoiceRenderer() }
    private var lastValidPlan = planProfile.getItemAt(0)
    private val weeklyQuotaLabel = LabelField(WEEKLY_QUOTA)
    private val weeklyResetLabel = LabelField(WEEKLY_RESET)
    private val fiveHourQuotaLabel = LabelField(FIVE_HOUR_QUOTA)
    private val fiveHourResetLabel = LabelField(FIVE_HOUR_RESET)
    private val requestLabel = LabelField(LAST_REQUEST)
    private val labelFields = listOf(requestLabel, weeklyQuotaLabel, weeklyResetLabel, fiveHourQuotaLabel, fiveHourResetLabel)
    private val quota = JCheckBox("Show weekly quota")
    val colorWeeklyQuota = JCheckBox("Color weekly quota")
    private val reset = JCheckBox("Show weekly reset")
    private val fiveQuota = JCheckBox("Show 5h quota")
    private val fiveReset = JCheckBox("Show 5h reset")
    private val reportedPools = JCheckBox("Show limits with an unverified reset schedule")
    private val estimate = JCheckBox("Estimate weekly token budget")
    private val fiveEstimate = JCheckBox("Estimate five-hour token budget")
    private val requestPercent = JCheckBox("Show percentage used for Last request")
    private val requestFivePercent = JCheckBox("Show five-hour percentage used for Last request")
    var weeklyShareChanged: () -> Unit = {}

    fun setWeeklyShare(selected: Boolean) {
        requestPercent.isSelected = selected
        updatePreview()
    }

    private val requestMetrics = TokenMetricSettings(::updatePreview)
    private var display = DisplayPreferences()
    private val warnings = List(4) { JLabel() }
    private val percentMode = JComboBox(QuotaPercentMode.entries.toTypedArray())
    private val fivePercentMode = JComboBox(QuotaPercentMode.entries.toTypedArray())
    private var explicitFivePercentMode = false
    private val source = JComboBox<ScopeChoice>()
    private val fiveSource = JComboBox<ScopeChoice>()
    val previewState =
        JComboBox(arrayOf("Collected snapshot", "Sample totals", "Unavailable", "Loading", "Stale", "Expired"))
    val preview = JPanel(FlowLayout(FlowLayout.LEADING, 4, 2))
    val requestSettings = SettingsForm()
    private val refreshTimer = Timer(1000) { refreshAvailability() }

    init {
        border = JBUI.Borders.emptyBottom(8)
        fun row(label: String, control: JComponent, help: String) {
            control.toolTipText = PluginTooltips.concise(help)
            val target = if (label.startsWith(LAST_REQUEST)) requestSettings else this
            target.addRow(JLabel(label).apply { labelFor = control; toolTipText = control.toolTipText }, control)
        }
        row("Last request label", requestLabel, "Text beside the last request value, up to 80 characters. Leave blank to hide its status-bar label.")
        row(
            "Last request percentage",
            requestPercent,
            "Show the request's approximate share of the selected weekly token budget."
        )
        row("Last request five-hour share", requestFivePercent, REQUEST_FIVE_HOUR_SHARE_HELP)
        requestMetrics.addRows(requestSettings)
        fun withWarning(control: JCheckBox, warning: JLabel): JPanel = JPanel(BorderLayout(4, 0)).apply {
            add(control, BorderLayout.CENTER); add(warning, BorderLayout.EAST)
        }
        section("Plan capabilities")
        row("Account quota limits", planProfile, "Choose the quota limits confirmed for this account.")
        row("Other quota pools", reportedPools, "Show quota pools whose reset schedule is not verified.")
        planProfile.addActionListener {
            (planProfile.selectedItem as? QuotaPlanProfile)?.let { lastValidPlan = it }
            if (!updating) refreshAvailability()
        }
        reportedPools.addActionListener { if (!updating) refreshAvailability() }
        section(WEEKLY_QUOTA)
        row("Percentage", withWarning(quota, warnings[0]), "Show the latest recorded weekly quota percentage.")
        row(PERCENTAGE_LABEL, weeklyQuotaLabel, QUOTA_LABEL_HELP)
        row("Reset time", withWarning(reset, warnings[1]), "Show time until reset, updated after each collection.")
        row(RESET_LABEL, weeklyResetLabel, QUOTA_LABEL_HELP)
        row("Quota data", source, "Use the newest reading or choose a specific local source.")
        section("Five-hour quota")
        row(
            "Percentage",
            withWarning(fiveQuota, warnings[2]),
            "Show the recorded five-hour quota percentage when available."
        )
        row(PERCENTAGE_LABEL, fiveHourQuotaLabel, QUOTA_LABEL_HELP)
        row("Reset time", withWarning(fiveReset, warnings[3]), "Show time until reset, updated after each collection.")
        row(RESET_LABEL, fiveHourResetLabel, QUOTA_LABEL_HELP)
        row("Quota data", fiveSource, "Use the newest reading or choose a specific local source.")
        row("Five-hour percentage display", fivePercentMode,
            "Choose used or remaining for the reported five-hour quota and its estimated token count.")
        listOf(source, fiveSource).forEach { combo ->
            combo.renderer = DefaultListCellRenderer().apply { putClientProperty("html.disable", true) }
            combo.addActionListener { if (!updating) refreshAvailability() }
        }
        section("Percentage display")
        row("Weekly and other pools", percentMode, "Choose used or remaining for the weekly quota and other reported pools.")
        section("Token budget estimate")
        row("Weekly budget", estimate, "Estimate from local usage after at least 1% is used.")
        row("Five-hour budget", fiveEstimate,
            "Show estimated tokens used or remaining with the five-hour quota after at least 1% is reported used.")
        addRow(JLabel(""), JLabel("An estimate, not a provider allowance. Incomplete logs can affect it."))
        labelFields.forEach { field ->
            field.document.addDocumentListener(object : DocumentListener {
                override fun insertUpdate(e: DocumentEvent) {
                    if (!updating) field.textEntered()
                    updatePreview()
                }
                override fun removeUpdate(e: DocumentEvent) = updatePreview()
                override fun changedUpdate(e: DocumentEvent) = updatePreview()
            })
        }
        requestPercent.addActionListener { weeklyShareChanged() }
        listOf(percentMode, fivePercentMode, previewState).forEach { it.addActionListener { updatePreview() } }
        listOf(
            quota,
            colorWeeklyQuota,
            reset,
            fiveQuota,
            fiveReset,
            estimate,
            fiveEstimate,
            requestPercent,
            requestFivePercent,
            reportedPools
        ).forEach { it.addActionListener { updatePreview() } }
        addHierarchyListener {
            if (it.changeFlags and HierarchyEvent.SHOWING_CHANGED.toLong() != 0L) {
                if (isShowing && !closed) {
                    refreshAvailability(); refreshTimer.start()
                } else refreshTimer.stop()
            }
        }
    }

    fun validateDraft() {
        requestMetrics.validateDraft()
        labelFields.forEach { field -> validateSetting(field) { validateStatusLabel(field.savedLabel) } }
        validateSetting(source) { options().validate() }
    }

    fun options(): AnalyticsDisplayOptions {
        val mode = percentMode.selectedItem as QuotaPercentMode
        val layout = requestMetrics.value()
        return AnalyticsDisplayOptions(
            lastRequestLabel = requestLabel.savedLabel,
            weeklyQuotaLabel = weeklyQuotaLabel.savedLabel,
            weeklyResetLabel = weeklyResetLabel.savedLabel,
            fiveHourQuotaLabel = fiveHourQuotaLabel.savedLabel,
            fiveHourResetLabel = fiveHourResetLabel.savedLabel,
            showQuota = quota.isSelected,
            colorWeeklyQuota = colorWeeklyQuota.isSelected,
            showReset = reset.isSelected,
            quotaPercentMode = mode,
            fiveHourPercentMode = (fivePercentMode.selectedItem as QuotaPercentMode).takeIf { explicitFivePercentMode || it != mode },
            quotaScope = (source.selectedItem as? ScopeChoice)?.id.orEmpty(),
            showFiveHourQuota = fiveQuota.isSelected,
            showFiveHourReset = fiveReset.isSelected,
            fiveHourScope = (fiveSource.selectedItem as? ScopeChoice)?.id.orEmpty(),
            estimateBudget = estimate.isSelected,
            estimateFiveHourBudget = fiveEstimate.isSelected,
            lastRequestPercentUsed = requestPercent.isSelected,
            lastRequestFiveHourPercentUsed = requestFivePercent.isSelected,
            lastRequestMetricOrder = layout.order,
            lastRequestTokenPrefix = layout.tokenPrefix,
            lastRequestWeeklyPrefix = layout.weeklyPrefix,
            lastRequestFiveHourPrefix = layout.fiveHourPrefix,
            lastRequestStyle = requestLabel.savedStyle,
            weeklyQuotaStyle = weeklyQuotaLabel.savedStyle,
            weeklyResetStyle = weeklyResetLabel.savedStyle,
            fiveHourQuotaStyle = fiveHourQuotaLabel.savedStyle,
            fiveHourResetStyle = fiveHourResetLabel.savedStyle,
            planProfile = selectedPlan(),
            showReportedPools = reportedPools.isSelected,
        )
    }

    private fun selectedPlan(): QuotaPlanProfile =
        (planProfile.selectedItem as? QuotaPlanProfile)?.also { lastValidPlan = it } ?: lastValidPlan

    private inline fun editOptions(edit: () -> Unit) {
        val previouslyUpdating = updating
        updating = true
        try {
            edit()
        } finally {
            updating = previouslyUpdating
        }
        if (!updating) refreshAvailability()
    }

    fun reset(options: AnalyticsDisplayOptions) = editOptions {
        planProfile.selectedItem = options.planProfile
        reportedPools.isSelected = options.showReportedPools
        weeklyQuotaLabel.load(options.weeklyQuotaLabel, options.weeklyQuotaStyle)
        weeklyResetLabel.load(options.weeklyResetLabel, options.weeklyResetStyle)
        fiveHourQuotaLabel.load(options.fiveHourQuotaLabel, options.fiveHourQuotaStyle)
        fiveHourResetLabel.load(options.fiveHourResetLabel, options.fiveHourResetStyle)
        colorWeeklyQuota.isSelected = options.colorWeeklyQuota
        requestLabel.load(options.lastRequestLabel, options.lastRequestStyle)
        quota.isSelected = options.showQuota
        reset.isSelected = options.showReset
        fiveQuota.isSelected = options.showFiveHourQuota; fiveReset.isSelected = options.showFiveHourReset
        estimate.isSelected = options.estimateBudget; percentMode.selectedItem = options.quotaPercentMode
        explicitFivePercentMode = options.fiveHourPercentMode != null
        fivePercentMode.selectedItem = options.percentMode(300)
        fiveEstimate.isSelected = options.estimateFiveHourBudget
        requestPercent.isSelected = options.lastRequestPercentUsed
        requestFivePercent.isSelected = options.lastRequestFiveHourPercentUsed
        requestMetrics.load(options.lastRequestMetricLayout())
        for ((combo, pin) in listOf(source to options.quotaScope, fiveSource to options.fiveHourScope)) {
            val choice = ScopeChoice(pin, pin.ifEmpty { "Automatic — latest reading" })
            updateSettingsChoices(combo, listOf(choice), choice)
        }
    }

    private fun refreshAvailability() {
        if (updating || closed) return
        val data = snapshot()
        refreshScopes(data)
        val options = options()
        val capabilities = options.capabilities()
        val weekly = capabilities.weekly
        val five = capabilities.fiveHour
        source.isEnabled = weekly || options.quotaScope.isNotEmpty()
        fiveSource.isEnabled = five || options.fiveHourScope.isNotEmpty()
        colorWeeklyQuota.isEnabled = weekly
        refreshMetricControls(capabilities)
        estimate.isEnabled = QuotaEligibility.budget(capabilities)
        requestPercent.isEnabled = QuotaEligibility.budget(capabilities)
        fiveEstimate.isEnabled = QuotaEligibility.budget(capabilities, 300)
        requestMetrics.updateFiveHourAvailability(
            requestFivePercent, REQUEST_FIVE_HOUR_SHARE_HELP, FIVE_HOUR_PLAN_REQUIRED.takeUnless { fiveEstimate.isEnabled }
        )
        fivePercentMode.isEnabled = QuotaEligibility.metric(capabilities, 300, reset = false).enabled
        SettingsHelp.attach(
            estimate, if (estimate.isEnabled) "Estimate a weekly token budget from local usage and quota readings."
            else "Available only for Codex plans covered by the token-budget estimation policy."
        )
        SettingsHelp.attach(
            requestPercent,
            if (requestPercent.isEnabled) "Show this request's approximate share of the weekly token budget."
            else "Available only for Codex plans covered by the token-budget estimation policy."
        )
        percentMode.isEnabled = weekly || options.showReportedPools
        refreshWarnings(data, options, capabilities)
        updatePreview()
    }

    private fun refreshWarnings(data: UsageSnapshot, options: AnalyticsDisplayOptions, capabilities: PlanCapabilities) {
        listOf(10080, 300).forEachIndexed { index, duration ->
            val applicable = QuotaEligibility.window(capabilities, duration)
            val reading = QuotaPresentation.select(data, options, duration)
            listOf(false, true).forEachIndexed { offset, isReset ->
                val message = if (applicable) reading.warning(isReset) else null
                warnings[index * 2 + offset].apply {
                    icon = if (message == null) null else AllIcons.General.Warning
                    toolTipText =
                        if (message == null) null else "Review quota availability and freshness on the usage details warnings page."
                    accessibleContext.accessibleName = message ?: "Quota data available"
                }
            }
        }
    }

    private fun refreshScopes(data: UsageSnapshot) {
        for ((combo, duration) in listOf(source to 10080, fiveSource to 300)) {
            val selected = (combo.selectedItem as? ScopeChoice)?.id.orEmpty()
            val scopes = data.analytics.quotaObservations.filter { it.usage.windowMinutes == duration }
                .map(QuotaPresentation::scope).distinct()
            val choices = listOf(ScopeChoice("", "Automatic — latest reading")) +
                    (scopes + listOfNotNull(selected.takeIf { it.isNotEmpty() })).distinct().sorted().map {
                        ScopeChoice(it, it + if (it !in scopes) " (unavailable)" else "")
                    }
            if ((0 until combo.itemCount).map(combo::getItemAt) != choices) {
                updating = true
                try {
                    updateSettingsChoices(combo, choices, choices.first { it.id == selected })
                } finally {
                    updating = false
                }
            }
            val visible = choices.size > 1
            if (combo.isVisible != visible) setSettingVisible(combo, visible, planProfile)
        }
    }

    private fun refreshMetricControls(capabilities: PlanCapabilities) {
        for ((duration, percentageControls, resetControls) in listOf(
            Triple(
                10080,
                listOf(quota, weeklyQuotaLabel, colorWeeklyQuota),
                listOf(reset, weeklyResetLabel)
            ),
            Triple(
                300,
                listOf(fiveQuota, fiveHourQuotaLabel),
                listOf(fiveReset, fiveHourResetLabel)
            )
        )) {
            for ((controls, resetMetric) in listOf(percentageControls to false, resetControls to true)) {
                val decision = QuotaEligibility.metric(capabilities, duration, resetMetric)
                controls.forEach {
                    it.isEnabled = decision.enabled
                    if (!decision.enabled) SettingsHelp.attach(it, decision.reason)
                    else SettingsHelp.attach(
                        it, when (it) {
                            quota, fiveQuota -> "Show the latest recorded quota percentage."
                            reset, fiveReset -> "Show the time remaining until the recorded reset."
                            colorWeeklyQuota -> "Color the weekly quota using the shared palette."
                            else -> QUOTA_LABEL_HELP
                        }
                    )
                }
            }
        }
    }

    fun updateDisplay(preferences: DisplayPreferences) {
        display = preferences.normalized()
        updatePreview()
    }

    fun vendor(vendor: UsageVendor) = editOptions {
        val choices = QuotaPlanProfile.forVendor(vendor)
        updateSettingsChoices(planProfile, choices, selectedPlan().takeIf { it in choices } ?: QuotaPlanProfile.UNKNOWN)
    }

    /** Install an account's final scheme before exposing its replacement model to listeners. */
    fun account(vendor: UsageVendor, options: AnalyticsDisplayOptions) = editOptions {
        val choices = QuotaPlanProfile.forVendor(vendor)
        require(options.planProfile in choices) { "The quota scheme belongs to another vendor" }
        updateSettingsChoices(planProfile, choices, options.planProfile)
        reset(options)
    }

    private fun updatePreview() {
        if (updating || closed) return
        val options = options()
        val capabilities = options.capabilities()
        val weeklyShare = QuotaEligibility.budget(capabilities) &&
            options.lastRequestPercentUsed
        val fiveHourShare = QuotaEligibility.budget(capabilities, 300) && options.lastRequestFiveHourPercentUsed
        requestMetrics.updateOrderVisibility(weeklyShare || fiveHourShare, requestLabel)
        val data = if (previewState.selectedIndex == 0) snapshot() else sampleSnapshot(previewState.selectedIndex)
        preview.removeAll()
        val effective =
            if (previewState.selectedIndex == 0) options else options.copy(quotaScope = "", fiveHourScope = "")
        WidgetText.values(data, display, showLastRequest = true, options = effective)
            .filter { it.id != "state" || data.loading }
            .forEach { value ->
                preview.add(JLabel().apply {
                    font = WidgetAppearance.font(display, font)
                    putClientProperty("html.disable", !WidgetAppearance.usesHtml(value))
                    text = WidgetAppearance.text(value, foreground)
                    accessibleContext.accessibleName = value.accessibleText
                    toolTipText = "Preview quota values using the current draft settings and selected sample state."
                })
            }
        preview.revalidate(); preview.repaint()
    }

    override fun close() {
        closed = true; refreshTimer.stop()
    }

    companion object {
        internal fun sampleSnapshot(state: Int): UsageSnapshot {
            val now = Instant.parse("2026-11-04T12:00:00Z")
            val observed = if (state == 4) now.minusSeconds(1200) else now
            val weekly = QuotaObservation(
                "sample",
                observed,
                QuotaUsage("sample", 20.0, now.plusSeconds(86400).epochSecond, "secondary")
            )
            val five = QuotaObservation(
                "sample",
                observed,
                QuotaUsage("sample", 40.0, now.plusSeconds(7200).epochSecond, "primary", 300)
            )
            return UsageSnapshot(
                loading = state == 3, storedEvents = 1, evaluatedAt = if (state == 5) now.plusSeconds(86400) else now,
                collection = CollectionSnapshot(lastCompleted = now),
                analytics = UsageAnalytics(
                    lastRequest = RequestReading(
                        observed,
                        RequestUsage(RequestCounters(1230, 1000, null, 230, null), "Sample data")
                    ),
                    quotaObservations = if (state == 2) emptyList() else listOf(weekly, five)
                ),
                budgetEstimates = mapOf(
                    QuotaPresentation.scope(weekly) to QuotaBudgetEstimate.calculate(
                        weekly, 70_460_000, ResetWindowResolver.forBudget(weekly)
                    ),
                    QuotaPresentation.scope(five) to QuotaBudgetEstimate.calculate(
                        five, 2_460_000, ResetWindowResolver.forBudget(five)
                    ),
                )
            )
        }
    }
}
