package local.aiusagetrackers

import java.awt.Color
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant


/** Presentation-only shares of an illustrative token budget. */
data class QuotaMetricPresentation(val budget: BigDecimal?, val explanation: String, val stale: Boolean = false,
    val reset: Instant? = null, val evaluatedAt: Instant? = null,
    val applicable: Boolean = true) {
    fun tracker(
        value: StatusValue,
        definition: TrackerDefinition,
        preferences: DisplayPreferences,
        fiveHour: QuotaMetricPresentation? = null,
        periodPrefix: String = "",
    ): StatusValue {
        val goal = goal(definition)
        val shortBudget = fiveHour.takeIf { definition.showFiveHourPercentUsed && definition.supportsFiveHourShare() }
        val fiveHourColorMinutes = if (shortBudget != null && definition.colorByQuotaGoal &&
            preferences.coloringEnabled && preferences.separateFiveHourColors) {
            if (definition.unit == SpanUnit.HOUR) definition.amount * 60 else definition.amount
        } else null
        val metrics = definition.metricLayout()
        val base = present(value, definition.showPercentUsed, goal,
            definition.colorByQuotaGoal && goal != null, shortBudget, fiveHourColorMinutes) { shares ->
            if (definition.usesComposedLayout()) {
                composeTracker(value, definition, shares, preferences.advancedTrackerLayout, periodPrefix)
            } else composeMetrics(value, metrics, shares)
        }
        if (!applicable || !preferences.weeklyPacing || !definition.colorByQuotaGoal ||
            definition.mode != PeriodMode.PROVIDER_WEEK || goal == null) return base
        val end = reset ?: return base.copy(quotaGoalRatio = null, warnings = base.warnings + "Time-based quota colors need a current weekly reset time.")
        val now = evaluatedAt ?: return base.copy(quotaGoalRatio = null)
        if (now >= end || now < end.minusSeconds(604800) || budget == null || budget <= BigDecimal.ZERO) return base.copy(quotaGoalRatio = null)
        val remaining = Duration.between(now, end)
        // Below six whole days remaining starts the second allowance day.
        val allowanceDays = (7 - remaining.toDays()).coerceIn(1, 7).toBigDecimal()
        val target = BigDecimal(100).multiply(allowanceDays).divide(BigDecimal(7), MathContext.DECIMAL128)
        val ratio = value.raw?.takeIf { it >= BigDecimal.ZERO }?.multiply(BigDecimal(7))
            ?.divide(budget.multiply(allowanceDays), MathContext.DECIMAL128)
        return base.copy(quotaGoalRatio = ratio, description = base.description + " Weekly pacing target: ${target.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()}%.")
    }
    fun apply(
        value: StatusValue,
        showPercent: Boolean,
        goal: BigDecimal? = null,
        colorEnabled: Boolean = false,
        layout: TokenMetricLayout = TokenMetricLayout(),
        fiveHour: QuotaMetricPresentation? = null,
        fiveHourColorMinutes: Int? = null,
    ): StatusValue = present(value, showPercent, goal, colorEnabled, fiveHour, fiveHourColorMinutes) {
        composeMetrics(value, layout, it)
    }

    private data class Shares(
        val weekly: String?,
        val fiveHour: String?,
        val fiveHourRatio: BigDecimal?,
        val colorFiveHour: Boolean,
    )

    private fun present(
        value: StatusValue,
        showPercent: Boolean,
        goal: BigDecimal?,
        colorEnabled: Boolean,
        fiveHour: QuotaMetricPresentation?,
        fiveHourColorMinutes: Int?,
        compose: (Shares) -> StatusValue,
    ): StatusValue {
        val weeklyVisible = applicable && showPercent
        val weeklyActive = applicable && (showPercent || colorEnabled)
        val weeklyPercent = if (weeklyActive) share(value.raw) else null
        val shortBudget = fiveHour?.takeIf { it.applicable }
        val fiveHourPercent = shortBudget?.share(value.raw)
        // One hour of the five-hour window allows 20 percent, or one percent per three minutes.
        val ratio = fiveHourColorMinutes?.let {
            fiveHourPercent?.multiply(BigDecimal(3))?.divide(it.toBigDecimal(), MathContext.DECIMAL128)
        }
        val arranged = compose(Shares(
            weekly = if (weeklyVisible) formatShare(weeklyPercent) else null,
            fiveHour = shortBudget?.let { formatShare(fiveHourPercent) },
            fiveHourRatio = ratio,
            colorFiveHour = fiveHourColorMinutes != null,
        ))
        val weeklyValue = if (weeklyActive) annotate(arranged).copy(
            quotaGoalRatio = goal?.let { weeklyPercent?.divide(it, MathContext.DECIMAL128) },
            quotaColorEnabled = colorEnabled,
        ) else arranged
        return shortBudget?.annotate(weeklyValue) ?: weeklyValue
    }

    private fun composeMetrics(
        value: StatusValue, layout: TokenMetricLayout, shares: Shares,
    ): StatusValue {
        val parts = layout.parts(value.text, shares.weekly, shares.fiveHour)
        val fiveHourColor = if (shares.colorFiveHour) {
            val index = parts.indexOfFirst { it.first == TokenMetric.FIVE_HOUR }
            if (index < 0) null else QuotaColorSpan(
                start = parts.take(index).sumOf { it.second.length + 1 },
                length = parts[index].second.length,
                ratio = shares.fiveHourRatio,
            )
        } else null
        var offset = 0
        val dividers = parts.dropLast(1).map { (_, text) ->
            val separator = offset + text.length
            offset = separator + 1
            separator..separator
        }
        return value.copy(
            text = parts.joinToString("|") { it.second }, fiveHourColor = fiveHourColor, neutralRanges = dividers,
        )
    }

    private fun composeTracker(
        value: StatusValue, definition: TrackerDefinition,
        shares: Shares, custom: Boolean, periodPrefix: String,
    ): StatusValue {
        val layout = TrackerLayout.of(definition)
        val parts = trackerComponentTexts(definition, value.text, shares.weekly, shares.fiveHour, value.label)
        val selected = layout.order.filter { parts[it] != null }
        val text = StringBuilder()
        val neutral = mutableListOf<IntRange>()
        var fiveHourColor: QuotaColorSpan? = null
        val firstMetric = selected.firstOrNull { it != TrackerComponent.LABEL }
        selected.forEachIndexed { index, component ->
            if (index > 0) {
                val gap = layout.separator(component, selected.first(), index, custom)
                if (gap.isNotEmpty()) neutral += text.length until text.length + gap.length
                text.append(gap)
            }
            if (component == firstMetric && periodPrefix.isNotEmpty()) {
                neutral += text.length until text.length + periodPrefix.length
                text.append(periodPrefix)
            }
            val part = parts.getValue(component).orEmpty()
            if (component == TrackerComponent.LABEL) neutral += text.length until text.length + part.length
            if (component == TrackerComponent.FIVE_HOUR && shares.colorFiveHour) {
                fiveHourColor = QuotaColorSpan(text.length, part.length, shares.fiveHourRatio)
            }
            text.append(part)
        }
        return value.copy(text = text.toString(), style = HIDDEN_LABEL_STYLE, composedTracker = true,
            composedTrackerLabelVisible = TrackerComponent.LABEL in selected,
            neutralRanges = neutral, fiveHourColor = fiveHourColor)
    }

    private fun share(tokens: BigDecimal?): BigDecimal? =
        tokens?.takeIf { it >= BigDecimal.ZERO }?.let { used ->
            budget?.takeIf { it > BigDecimal.ZERO }?.let { used.multiply(BigDecimal(100)).divide(it, MathContext.DECIMAL128) }
        }

    private fun formatShare(percent: BigDecimal?): String =
        percent?.setScale(1, RoundingMode.HALF_UP)?.stripTrailingZeros()?.toPlainString()?.plus("%") ?: "—"

    internal fun shareText(tokens: Long?): String = formatShare(share(tokens?.toBigDecimal()))

    private fun annotate(value: StatusValue): StatusValue =
        value.copy(
            description = listOf(value.description, explanation).filter { it.isNotEmpty() }.joinToString(" "),
            state = if (stale && value.state == StatusValueState.AVAILABLE) StatusValueState.STALE else value.state,
            warnings = value.warnings + if (budget == null || stale) listOf(explanation) else emptyList(),
        )

    companion object {
        fun forTracker(
            snapshot: UsageSnapshot, options: AnalyticsDisplayOptions, definition: TrackerDefinition,
            windowMinutes: Int = 10080,
        ): QuotaMetricPresentation =
            select(
                QuotaPresentation.forPool(snapshot, definition.quotaPoolId),
                if (definition.quotaPoolId.isBlank()) options else options.copy(quotaScope = "", fiveHourScope = ""),
                windowMinutes,
            )

        fun select(
            snapshot: UsageSnapshot, options: AnalyticsDisplayOptions, windowMinutes: Int = 10080,
        ): QuotaMetricPresentation {
            val label = if (windowMinutes == 300) "five-hour" else "weekly"
            if (!QuotaEligibility.budget(options.capabilities(), windowMinutes)) return QuotaMetricPresentation(null,
                "The selected plan does not support $label token-budget estimates.", applicable = false)
            val selected = QuotaPresentation.select(snapshot, options, windowMinutes)
            val reading = selected.reading
            val estimate = selected.matchingEstimate(snapshot)
            val budget = estimate?.total?.takeIf { it > BigDecimal.ZERO }
            return QuotaMetricPresentation(
                budget,
                if (budget == null) "$label percentage unavailable: ${selected.warning(false) ?: estimate?.explanation ?: "no usable token budget estimate"}"
                else "Approximate share of the $label token budget. Estimate based on local tokens and the reported quota percentage. Missing logs can affect it.${selected.warning(false)?.let { " $it" }.orEmpty()}",
                selected.stale && budget != null,
                reading?.usage?.resetsAt?.let(Instant::ofEpochSecond), snapshot.evaluatedAt,
            )
        }

        fun goal(definition: TrackerDefinition): BigDecimal? {
            if (definition.amount < 1 || definition.mode in setOf(PeriodMode.FIXED, PeriodMode.REPEATING)) return null
            val rate = when (definition.unit) {
                SpanUnit.MINUTE -> {
                    if (definition.amount > 10080) return null
                    return BigDecimal("2.5").multiply(BigDecimal(definition.amount)).divide(BigDecimal(60), MathContext.DECIMAL128).min(BigDecimal(100))
                }
                SpanUnit.HOUR -> if (definition.amount <= 168) BigDecimal("2.5") else return null
                SpanUnit.DAY -> if (definition.amount <= 7) BigDecimal(20) else return null
                SpanUnit.WEEK -> if (definition.amount == 1) BigDecimal(100) else return null
                SpanUnit.MONTH -> return null
            }
            return rate.multiply(BigDecimal(definition.amount)).min(BigDecimal(100))
        }

        fun color(ratio: BigDecimal): Color = UsagePalette.parse(DisplayPreferences().palette).color(ratio)
    }
}
