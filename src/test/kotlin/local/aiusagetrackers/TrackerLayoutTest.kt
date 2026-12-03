package local.aiusagetrackers

import java.awt.Color
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackerLayoutTest {
    @Test
    fun positionalReferencesKeepTheirComponentIdentityWhenTheSelectionChanges() {
        val active = listOf(TrackerComponent.TOKENS, TrackerComponent.WEEKLY, TrackerComponent.FIVE_HOUR)
        val edited = TrackerLayout.of(TrackerDefinition()).replaceActive(active, "$3, $1|$2")
        val stored = TrackerDefinition(trackerLayoutOrder = edited.orderKey(), trackerLayoutSeparators = edited.separatorKey())
        val restored = TrackerLayout.of(stored)
        assertEquals("$3, $1|$2", restored.expression(active))
        assertEquals("$1|$2", restored.expression(active.dropLast(1)))
        assertEquals("$1: $4, $2|$3", restored.expression(TrackerComponent.entries))
    }

    @Test
    fun expressionsValidateReferencesAndPreserveLiteralSeparators() {
        val active = listOf(TrackerComponent.LABEL, TrackerComponent.WEEKLY)
        val layout = TrackerLayout.of(TrackerDefinition())
        val literal = "$1  $$ / $2"
        assertEquals(literal, layout.replaceActive(active, literal).expression(active))
        for (invalid in listOf("$1", "$1|$1", "$1|$3", "$10|$2", " $1|$2", "$1|$2 ", "$1 $ $2")) {
            assertFailsWith<IllegalArgumentException>(invalid) { layout.replaceActive(active, invalid) }
        }
    }

    @Test
    fun renderingHidesTokensAndKeepsNeutralAndFiveHourRangesAligned() {
        val active = listOf(TrackerComponent.LABEL, TrackerComponent.WEEKLY, TrackerComponent.FIVE_HOUR)
        val definition = TrackerDefinition(name = "Short", unit = SpanUnit.HOUR, amount = 2,
            showTokenCount = false, showPercentUsed = true, showFiveHourPercentUsed = true, colorByQuotaGoal = true)
        val layout = TrackerLayout.of(definition).replaceActive(active, "$3,  $1/$2")
        val tracker = definition.copy(trackerLayoutOrder = layout.orderKey(), trackerLayoutSeparators = layout.separatorKey())
        val budget = QuotaMetricPresentation(BigDecimal(1_000), "")
        val value = budget.tracker(StatusValue(tracker.id, tracker.name, "100", BigDecimal(100)), tracker,
            DisplayPreferences(advancedTrackerLayout = true), budget, "09:00: ")
        assertEquals("09:00: 10%,  Short/10%", value.displayText())
        val color = requireNotNull(value.fiveHourColor)
        assertEquals("10%", value.text.substring(color.start, color.start + color.length))
        assertEquals(listOf("09:00: ", ",  ", "Short", "/"), value.neutralRanges.map(value.text::substring))
        assertTrue("&nbsp;&nbsp;" in WidgetAppearance.text(value, Color.BLACK))
    }

    @Test
    fun blankLabelIsOmittedEvenWhenItHasAPositionInTheLayout() {
        val tracker = TrackerDefinition(name = " ", tokenPrefix = "Tokens: ", weeklyPrefix = "Week: ",
            trackerLayoutOrder = "LABEL,TOKENS,WEEKLY,FIVE_HOUR", showPercentUsed = true)
        val budget = QuotaMetricPresentation(BigDecimal(1_000), "")
        val value = budget.tracker(StatusValue(tracker.id, tracker.displayName(), "200", BigDecimal(200)), tracker,
            DisplayPreferences())
        val parts = trackerComponentTexts(tracker, "200", budget.shareText(200), null)
        assertEquals("Tokens: 200|Week: 20%", value.displayText())
        assertEquals(listOf("Tokens: 200", "Week: 20%"), parts.values.filterNotNull())
        assertFalse(value.composedTrackerLabelVisible)
    }

    @Test
    fun legacyGlobalSelectionBecomesIndividualSettingsOnlyOnce() {
        val state = UsageSettings.SettingsState().apply {
            analyticsDisplay.planProfile = QuotaPlanProfile.CODEX_WEEKLY
            display.allTokenPercentUsed = true
            trackers = mutableListOf(TrackerDefinition(), TrackerDefinition(accountId = "unmapped"))
        }
        val settings = UsageSettings()
        settings.loadState(state)
        assertEquals(listOf(true, false), settings.trackers.map { it.showPercentUsed })
        assertTrue(settings.analyticsDisplay.lastRequestPercentUsed)
        settings.loadState(settings.state.apply { trackers.first().showPercentUsed = false })
        assertFalse(settings.trackers.first().showPercentUsed)
    }

    @Test
    fun newLayoutAndEditorPreferenceRoundTrip() {
        val tracker = TrackerDefinition(showTokenCount = false, trackerLayoutOrder = "WEEKLY,LABEL,TOKENS,FIVE_HOUR",
            trackerLayoutSeparators = "$1 / ")
        val prefs = DisplayPreferences(advancedTrackerLayout = true)
        val text = TrackerConfigurationJson.encode(TrackerConfiguration(listOf(tracker), prefs))
        val decoded = TrackerConfigurationJson.decode(text)
        assertEquals(tracker, decoded.trackers.single().copy(id = tracker.id))
        assertFalse(decoded.trackers.single().showTokenCount)
        assertEquals(prefs, decoded.display)
    }
}
