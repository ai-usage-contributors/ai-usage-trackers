package local.aiusagetrackers

import java.awt.Container
import java.awt.Point
import java.awt.event.ActionEvent
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import java.time.Instant
import javax.swing.*
import kotlin.test.*

class SettingsInputRegressionTest {
    private fun controls(root: Container): List<JComponent> = root.components.flatMap {
        listOfNotNull(it as? JComponent) + if (it is Container) controls(it) else emptyList()
    }

    private fun input(root: Container, caption: String): JComponent = controls(root).filterIsInstance<JLabel>()
        .single { it.text == caption }.getClientProperty("settingsRow").let { (it as Pair<*, *>).second as JComponent }

    @Test fun periodDetailsRefreshKeepsTheCaretAtTheStart() = SwingUtilities.invokeAndWait {
        val details = createPeriodDetailsArea()
        details.text = "Calculating preview…"
        assertEquals(0, details.caretPosition)
        details.text = "Period details\n" + "A resolved interval and token total.\n".repeat(20)
        assertEquals(0, details.caretPosition)
        details.select(0, "Period details".length)
        assertEquals("Period details", details.selectedText)
    }

    @Test fun trackerComponentDragShowsFeedbackAndCommitsOnlyOnAValidDrop() = SwingUtilities.invokeAndWait {
        val tracker = TrackerDefinition(
            trackerLayoutOrder = "LABEL,TOKENS,FIVE_HOUR,WEEKLY", showPercentUsed = true, showTokenCount = false,
        )
        var changes = 0
        val editor = TrackerLayoutSettings { changes++ }
        val form = SettingsForm()
        editor.addRows(form)
        editor.load(tracker)
        editor.configure(advanced = false, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        editor.showOrderValues(mapOf(TrackerComponent.LABEL to "Today", TrackerComponent.WEEKLY to "17%"))
        val order = input(form, "Component order") as JScrollPane
        order.setSize(320, order.preferredSize.height)
        order.doLayout()
        order.viewport.doLayout()
        val strip = order.viewport.view as JPanel
        strip.doLayout()
        val label = strip.components.first() as JLabel
        val weekly = strip.components.last() as JLabel
        assertEquals(listOf("Today", ": ", "17%"), strip.components.map { (it as JLabel).text })
        val marker = Point(weekly.x + weekly.width - 1, weekly.y + weekly.height / 2)
        val grabbed = Point(label.x, label.y + label.height / 2)
        fun pixel(point: Point): Int {
            val image = BufferedImage(strip.width, strip.height, BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            try { strip.paint(graphics) } finally { graphics.dispose() }
            return image.getRGB(point.x, point.y)
        }
        fun mouse(id: Int, point: Point, button: Int) {
            val local = SwingUtilities.convertPoint(strip, point, label)
            val modifiers = if (id == MouseEvent.MOUSE_RELEASED) 0 else MouseEvent.BUTTON1_DOWN_MASK
            label.dispatchEvent(MouseEvent(label, id, 0, modifiers, local.x, local.y, 1, false, button))
        }

        val initialOutline = pixel(grabbed)
        val initialMarker = pixel(marker)
        val press = Point(label.x + 1, grabbed.y)
        val target = Point(weekly.x + weekly.width - 1, marker.y)
        val outside = Point(-10, -10)
        mouse(MouseEvent.MOUSE_PRESSED, press, MouseEvent.BUTTON1)
        assertNotEquals(initialOutline, pixel(grabbed))
        mouse(MouseEvent.MOUSE_DRAGGED, target, MouseEvent.NOBUTTON)
        assertNotEquals(initialMarker, pixel(marker))
        mouse(MouseEvent.MOUSE_DRAGGED, outside, MouseEvent.NOBUTTON)
        assertEquals(initialMarker, pixel(marker))
        mouse(MouseEvent.MOUSE_RELEASED, outside, MouseEvent.BUTTON1)
        assertEquals(initialOutline, pixel(grabbed))
        assertEquals(0, changes)

        mouse(MouseEvent.MOUSE_PRESSED, press, MouseEvent.BUTTON1)
        mouse(MouseEvent.MOUSE_DRAGGED, target, MouseEvent.NOBUTTON)
        mouse(MouseEvent.MOUSE_RELEASED, target, MouseEvent.BUTTON1)
        assertEquals("WEEKLY,TOKENS,FIVE_HOUR,LABEL", editor.applyTo(tracker).trackerLayoutOrder)
        assertEquals(initialOutline, pixel(grabbed))
        assertEquals(1, changes)

        editor.showOrderValues(mapOf(TrackerComponent.LABEL to "Today", TrackerComponent.WEEKLY to "17%"))
        assertEquals(listOf("17%", "|", "Today"), strip.components.map { (it as JLabel).text })
        val shortcut = KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, InputEvent.ALT_DOWN_MASK)
        val moveLeft = label.actionMap.get(label.inputMap.get(shortcut))
        moveLeft.actionPerformed(ActionEvent(label, ActionEvent.ACTION_PERFORMED, ""))
        assertEquals(tracker.trackerLayoutOrder, editor.applyTo(tracker).trackerLayoutOrder)
        assertEquals(2, changes)
    }

    @Test fun labelTextControlsLabelAvailabilityAndReferences() = SwingUtilities.invokeAndWait {
        val tracker = TrackerDefinition(name = "Today", trackerLayoutOrder = "LABEL,TOKENS,WEEKLY,FIVE_HOUR")
        val form = SettingsForm()
        val editor = TrackerLayoutSettings {}
        editor.addRows(form)
        editor.load(tracker)
        val label = controls(input(form, "Components")).filterIsInstance<JCheckBox>().first()
        editor.configure(advanced = true, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        assertTrue(label.isSelected)
        assertEquals("$1: $2", editor.field.text)
        assertFalse(input(form, "Component order").isVisible)
        editor.configure(advanced = true, labelAvailable = false, weeklyAvailable = true, fiveHourAvailable = false)
        assertFalse(label.isEnabled)
        assertFalse(label.isSelected)
        assertEquals("$1", editor.field.text)
        assertFalse(editor.applyTo(tracker.copy(name = " ")).showsTrackerLabel())
        editor.configure(advanced = true, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        assertTrue(label.isEnabled)
        assertTrue(label.isSelected)
        label.doClick()
        editor.configure(advanced = true, labelAvailable = false, weeklyAvailable = true, fiveHourAvailable = false)
        editor.configure(advanced = true, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        assertFalse(label.isSelected)
    }

    @Test fun componentLegendMatchesValuesToNamesWithoutChangingOrder() = SwingUtilities.invokeAndWait {
        val tracker = TrackerDefinition(trackerLayoutOrder = "TOKENS,LABEL,WEEKLY,FIVE_HOUR")
        val saved = mutableListOf<Boolean>()
        val editor = TrackerLayoutSettings(saveLegend = { saved.add(it) }) { error("Legend changed the tracker draft") }
        val form = SettingsForm()
        editor.addRows(form)
        editor.load(tracker)
        editor.configure(advanced = false, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        editor.showOrderValues(mapOf(TrackerComponent.LABEL to "Today", TrackerComponent.TOKENS to "17K"))
        val components = input(form, "Components") as JPanel
        val nameBadge = (components.getComponent(1) as JPanel).getComponent(0) as JLabel
        val order = input(form, "Component order") as JScrollPane
        val firstValue = (order.viewport.view as JPanel).getComponent(0) as JLabel
        val legend = input(form, "Legend") as JCheckBox
        assertTrue(nameBadge.isVisible)
        assertSame(nameBadge.icon, firstValue.icon)
        assertEquals("T", (firstValue.icon as TrackerComponentBadge).code)
        assertEquals("17K", firstValue.text)
        assertEquals("Usage in tokens: 17K", firstValue.accessibleContext.accessibleName)
        assertEquals(legend.toolTipText, controls(form).filterIsInstance<JLabel>().single { it.text == "Legend" }.toolTipText)

        legend.doClick()
        assertFalse(nameBadge.isVisible)
        assertNull(firstValue.icon)
        assertEquals(tracker, editor.applyTo(tracker))
        legend.doClick()
        assertSame(nameBadge.icon, firstValue.icon)

        editor.configure(advanced = true, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        assertFalse(legend.isVisible)
        assertFalse(nameBadge.isVisible)
        editor.configure(advanced = false, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        assertTrue(nameBadge.isVisible)
        assertEquals(listOf(false, true), saved)
    }

    @Test fun statusBarHelpIncludesTheAdvancedLayoutOnlyWhenVisible() = SwingUtilities.invokeAndWait {
        val form = SettingsForm()
        val category = SettingsCategory("Status bar", form)
        val editor = TrackerLayoutSettings {}
        editor.addRows(form)
        editor.load(TrackerDefinition())
        editor.configure(advanced = false, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        category.helpButton.doClick()
        assertTrue(category.helpButton.toolTipText.startsWith("Hide help"))
        val help = input(form, "Layout").getClientProperty("settingsRowHelp") as SettingHelpCell
        assertFalse(help.isVisible)
        editor.configure(advanced = true, labelAvailable = true, weeklyAvailable = true, fiveHourAvailable = false)
        assertTrue(help.isVisible)
        assertTrue("Spaces and separators" in help.text)
        assertEquals(help.text, editor.field.accessibleContext.accessibleDescription)
    }

    @Test fun metricOrderHidesIneligibleFiveHourMetricAndPreservesItsPosition() = SwingUtilities.invokeAndWait {
        val form = SettingsForm()
        val share = JCheckBox()
        val label = JLabel("Five-hour share")
        form.addRow(label, share)
        var orderChanges = 0
        val metrics = TokenMetricSettings { orderChanges++ }
        metrics.addRows(form)
        metrics.load(TokenMetricLayout(
            order = TokenMetricOrder.WEEKLY_FIVE_HOUR_TOKENS,
            fiveHourPrefix = "5h ",
        ))
        val order = input(form, "Metric order") as JComboBox<*>
        val prefix = input(form, "5h % prefix")
        val purpose = "Show the period's approximate five-hour share."
        val reason = "Choose a supported period of 1–5 hours or 1–299 minutes to show this share."
        val changesAfterLoad = orderChanges

        metrics.updateFiveHourAvailability(share, purpose, reason)
        assertFalse(share.isEnabled)
        assertEquals(reason, share.toolTipText)
        assertEquals(reason, label.accessibleContext.accessibleDescription)
        assertEquals(reason, label.toolTipText)
        assertFalse(prefix.isVisible)
        assertEquals(listOf("Tokens → Weekly %", "Weekly % → Tokens"),
            (0 until order.itemCount).map { order.getItemAt(it).toString() })
        assertEquals("Weekly % → Tokens", order.selectedItem?.toString())
        assertEquals(changesAfterLoad, orderChanges)

        order.selectedIndex = 0
        assertEquals(TokenMetricOrder.TOKENS_FIVE_HOUR_WEEKLY, metrics.value().order)
        metrics.updateFiveHourAvailability(share, purpose, null)
        assertTrue(share.isEnabled)
        assertEquals(purpose, share.accessibleContext.accessibleDescription)
        assertEquals(purpose, label.toolTipText)
        assertTrue(prefix.isVisible)
        assertEquals(6, order.itemCount)
        assertEquals("Tokens → 5h % → Weekly %", order.selectedItem?.toString())
        assertEquals("5h ", metrics.value().fiveHourPrefix)
        assertEquals(changesAfterLoad + 1, orderChanges)
    }

    @Test fun lastRequestOrderAndTooltipFollowTheAccountQuotaScheme() = SwingUtilities.invokeAndWait {
        AnalyticsSettingsPanel { UsageSnapshot() }.use { panel ->
            val options = AnalyticsDisplayOptions(lastRequestMetricOrder = TokenMetricOrder.FIVE_HOUR_WEEKLY_TOKENS)
            panel.reset(options.copy(planProfile = QuotaPlanProfile.CODEX_WEEKLY))
            val share = input(panel.requestSettings, "Last request five-hour share")
            val order = input(panel.requestSettings, "Metric order") as JComboBox<*>
            assertFalse(order.isVisible)
            panel.updateDisplay(DisplayPreferences(allTokenPercentUsed = true))
            assertFalse(order.isVisible)
            panel.setWeeklyShare(true)
            assertTrue(order.isVisible)
            panel.setWeeklyShare(false)
            assertFalse(order.isVisible)
            assertFalse(share.isEnabled)
            assertEquals(FIVE_HOUR_PLAN_REQUIRED, share.accessibleContext.accessibleDescription)
            assertEquals("Weekly % → Tokens", order.selectedItem?.toString())
            panel.planProfile.selectedItem = QuotaPlanProfile.CODEX_WEEKLY_AND_FIVE_HOUR
            assertTrue(share.isEnabled)
            (share as JCheckBox).doClick()
            assertTrue(order.isVisible)
            assertEquals("5h % → Weekly % → Tokens", order.selectedItem?.toString())
            assertEquals(options.lastRequestMetricOrder, panel.options().lastRequestMetricOrder)
        }
    }

    @Test fun providerSelectorsFollowEligibleVendorsAndAccounts() = SwingUtilities.invokeAndWait {
        val panel = ProviderSettingsPanel({}, {})
        val config = ProviderConfiguration()
        val displayed = input(panel, "Displayed vendor")
        val carousel = input(panel, "Mode")
        val account = input(panel.advancedPanel, "Account to configure and display")
        assertFalse(displayed.isVisible)
        assertFalse(carousel.isVisible)
        assertFalse(account.isVisible)

        config.account(UsageVendor.CLAUDE)?.apply { verified = true; locations = "fixture" }
        val claude = config.vendors.single { it.vendor == UsageVendor.CLAUDE }
        claude.tracking = true
        config.profiles.add(ProviderProfile(id = "another-codex"))
        panel.reset(config)
        assertTrue(displayed.isVisible)
        assertTrue(carousel.isVisible)
        assertTrue(account.isVisible)

        config.display = config.display.enable(true, config.eligible())
        claude.tracking = false
        panel.reset(config)
        assertFalse(displayed.isVisible)
        assertTrue(carousel.isVisible)
        (carousel as JCheckBox).doClick()
        assertFalse(carousel.isVisible)
    }

    @Test fun quotaSourcesRevealReportsAndKeepUnavailablePinsEditable() = SwingUtilities.invokeAndWait {
        var data = UsageSnapshot()
        AnalyticsSettingsPanel { data }.use { panel ->
            val options = AnalyticsDisplayOptions(planProfile = QuotaPlanProfile.CODEX_WEEKLY_AND_FIVE_HOUR)
            panel.reset(options.copy(planProfile = QuotaPlanProfile.CODEX_WEEKLY, fiveHourScope = "missing/codex/300"))
            val weekly = quotaDataInput(panel, "Weekly quota")
            val fiveHour = quotaDataInput(panel, "Five-hour quota") as JComboBox<*>
            assertFalse(weekly.isVisible)
            assertTrue(fiveHour.isVisible)
            assertTrue(fiveHour.isEnabled)
            assertEquals("missing/codex/300", panel.options().fiveHourScope)
            fiveHour.selectedIndex = 0
            assertFalse(fiveHour.isVisible)

            val reading = QuotaObservation("local", Instant.EPOCH, QuotaUsage("codex", 20.0, null, "primary"))
            data = UsageSnapshot(analytics = UsageAnalytics(quotaObservations = listOf(reading)))
            panel.reset(panel.options())
            assertTrue(weekly.isVisible)
            assertFalse(fiveHour.isVisible)
        }
    }

    private fun quotaDataInput(root: Container, section: String): JComponent =
        input(category(root, section), "Quota data")

    private fun category(root: Container, section: String): SettingsCategory =
        controls(root).filterIsInstance<SettingsCategory>().single { it.header.text == section }

    @Test fun quotaLabelEditorsPreserveHiddenNamesPerAccountUntilEdited() = SwingUtilities.invokeAndWait {
        AnalyticsSettingsPanel { UsageSnapshot() }.use { panel ->
            val codex = AnalyticsDisplayOptions(
                weeklyQuotaLabel = "Personal quota", weeklyQuotaStyle = HIDDEN_LABEL_STYLE,
                weeklyResetLabel = "Personal reset", weeklyResetStyle = HIDDEN_LABEL_STYLE,
                fiveHourQuotaLabel = "Short quota", fiveHourQuotaStyle = HIDDEN_LABEL_STYLE,
                fiveHourResetLabel = "Short reset", fiveHourResetStyle = HIDDEN_LABEL_STYLE,
            )
            panel.account(UsageVendor.CODEX, codex)
            val fields = listOf("Weekly quota", "Five-hour quota").flatMap { title ->
                listOf("Percentage label", "Reset label").map { input(category(panel, title), it) as JTextField }
            }
            assertTrue(fields.all { it.text.isEmpty() })
            assertEquals(codex, panel.options())
            val claude = AnalyticsDisplayOptions(planProfile = QuotaPlanProfile.CLAUDE_WEEKLY, weeklyQuotaLabel = "Work")
            panel.account(UsageVendor.CLAUDE, claude)
            assertEquals("Work", fields.first().text)
            panel.account(UsageVendor.CODEX, codex)
            assertTrue(fields.all { it.text.isEmpty() })
            fields.forEach { it.text = "Replacement" }
            assertEquals(codex.copy(
                weeklyQuotaLabel = "Replacement", weeklyQuotaStyle = "",
                weeklyResetLabel = "Replacement", weeklyResetStyle = "",
                fiveHourQuotaLabel = "Replacement", fiveHourQuotaStyle = "",
                fiveHourResetLabel = "Replacement", fiveHourResetStyle = "",
            ), panel.options())
            fields.forEach { it.text = " " }
            panel.validateDraft()
            val blank = panel.options()
            panel.account(UsageVendor.CODEX, blank)
            assertTrue(fields.all { it.text.isEmpty() })
            assertEquals(blank, panel.options())
        }
    }

    @Test fun lastRequestBlankLabelRetainsAnAccessibleNameAndLoadsLegacyHiddenText() = SwingUtilities.invokeAndWait {
        val snapshot = UsageSnapshot(loading = false)
        AnalyticsSettingsPanel { snapshot }.use { panel ->
            val label = input(panel.requestSettings, "Last request label") as JTextField
            panel.reset(AnalyticsDisplayOptions(lastRequestLabel = "Custom request", lastRequestStyle = "|true|"))
            assertEquals("", label.text)
            assertEquals("Custom request", panel.options().lastRequestLabel)
            label.text = "New request"
            assertEquals("", panel.options().lastRequestStyle)
            label.text = " "
            panel.validateDraft()
            val options = panel.options().normalized()
            assertEquals("", options.lastRequestLabel)
            val request = WidgetText.values(snapshot, DisplayPreferences(), showLastRequest = true, options = options)
                .single { it.id == "request" }
            assertEquals("unavailable", request.displayText())
            assertEquals("Last request: unavailable", request.accessibleText)
        }
    }

    @Test fun generalContainsBasicsAndAdvancedSharesVendorAndAccountDrafts() = SwingUtilities.invokeAndWait {
        val panel = ProviderSettingsPanel({}, {})
        assertTrue(controls(panel).filterIsInstance<JLabel>().none { it.text == "Account alias" })
        val prefix = input(panel, "Widget prefix") as JTextField
        prefix.text = "Personal"
        val vendor = input(panel, "Configure vendor") as JComboBox<*>
        vendor.selectedItem = UsageVendor.CLAUDE
        val advancedVendor = input(panel.advancedPanel, "Configure vendor") as JComboBox<*>
        assertEquals(UsageVendor.CLAUDE, advancedVendor.selectedItem)
        val alias = input(panel.advancedPanel, "Account alias") as JTextField
        alias.text = "Work Claude"
        advancedVendor.selectedItem = UsageVendor.CODEX
        assertEquals(UsageVendor.CODEX, vendor.selectedItem)
        assertEquals("Personal", prefix.text)
        assertEquals("Work Claude", panel.value().account(UsageVendor.CLAUDE)?.alias)
        assertFalse(input(panel.advancedPanel, "Quota and token capture folder").isVisible)
        assertTrue(controls(panel.advancedPanel).filterIsInstance<JTextArea>().filter { it.isEditable }.all { it.parent is JViewport })
        advancedVendor.selectedItem = UsageVendor.ANTIGRAVITY
        assertTrue(input(panel.advancedPanel, "Quota and token capture folder").isVisible)
        assertTrue(controls(panel.advancedPanel).filterIsInstance<JTextArea>().any {
            !it.isEditable && "headless" in it.text && "C:\\UsageCaptures" in it.text
        })
    }

    @Test fun editingSourceRetainsCaretSelectionAndDoesNotRebuildDisplayModel() {
        lateinit var panel: ProviderSettingsPanel
        lateinit var source: JTextArea
        lateinit var combo: JComboBox<*>
        lateinit var model: ComboBoxModel<*>
        SwingUtilities.invokeAndWait {
            panel = ProviderSettingsPanel({}, {})
            combo = input(panel, "Displayed vendor") as JComboBox<*>
            model = combo.model
            source = controls(panel.advancedPanel).filterIsInstance<JTextArea>().single { it.isEditable }
            source.text = "C:\\logs\\one\nC:\\logs\\two"
            source.select(3, 7)
            source.replaceSelection("usage")
            assertEquals(8, source.caretPosition)
        }
        // Drain the deferred document refresh before checking selection and model identity.
        SwingUtilities.invokeAndWait {
            assertSame(model, combo.model)
            assertEquals("C:\\usage\\one\nC:\\logs\\two", source.text)
            assertEquals(8, source.caretPosition)
            assertEquals(source.text, panel.value().account(UsageVendor.CODEX)?.locations)
        }
    }

    @Test fun identicalAccountChoicesPreserveModelAcrossRepeatedSelections() = SwingUtilities.invokeAndWait {
        val choices = listOf(AccountChoice("a", "Personal"), AccountChoice("b", "Work"))
        val combo = JComboBox<AccountChoice>()
        updateSettingsChoices(combo, choices, choices.first())
        val model = combo.model
        repeat(6) { index ->
            val selected = choices[index % 2]
            combo.selectedItem = selected
            updateSettingsChoices(combo, choices, selected)
            assertSame(model, combo.model)
            assertEquals(selected, combo.selectedItem)
        }
        updateSettingsChoices(combo, choices.map { it.copy(label = it.label + " renamed") }, choices.first().copy(label = "Personal renamed"))
        assertNotSame(model, combo.model)
        assertEquals("a", (combo.selectedItem as AccountChoice).id)
    }

    @Test fun groupHelpIsBesideInputsAndDoesNotToggleExpansion() = SwingUtilities.invokeAndWait {
        val draft = JTextField("unsaved")
        val category = SettingsCategory("Additional Codex folders", draft)
        category.helpButton.doClick()
        assertTrue(category.expanded)
        val help = controls(category).filterIsInstance<JTextArea>().single()
        assertTrue(help.isVisible)
        assertTrue("C:\\Users\\Alex\\.codex" in help.text)
        assertTrue("/home/alex/.codex" in help.text)
        val layout = help.parent.layout as java.awt.GridBagLayout
        assertEquals(2, layout.getConstraints(help).gridx)
        assertEquals(layout.getConstraints(draft).gridy, layout.getConstraints(help).gridy)
        assertNotNull(category.helpButton.icon)
        assertTrue(category.helpButton.text.isNullOrEmpty())
        assertFalse(category.helpButton.isBorderPainted)
        category.helpButton.doClick()
        assertFalse(help.isVisible)
        assertTrue(category.expanded)
        assertEquals("unsaved", draft.text)
    }

    @Test fun helpCellsFollowIndividualRowsAndLateRowsInheritTheToggle() = SwingUtilities.invokeAndWait {
        val form = SettingsForm()
        val zone = JTextField("Europe/Budapest")
        val name = JTextField("Daily")
        SettingsHelp.attach(name, "Name this tracker.")
        form.addRow(JLabel("Time zone"), zone)
        form.addRow(JLabel("Name"), name)
        val category = SettingsCategory("Period", form)
        val zoneHelp = zone.getClientProperty("settingsRowHelp") as SettingHelpCell
        val nameHelp = name.getClientProperty("settingsRowHelp") as SettingHelpCell
        assertFalse(zoneHelp.isVisible)
        category.helpButton.doClick()
        assertTrue(zoneHelp.isVisible); assertTrue(nameHelp.isVisible)
        assertTrue("Europe/Budapest" in zoneHelp.text)
        assertEquals("Name this tracker.", nameHelp.text)
        setSettingVisible(zone, false)
        assertFalse(zoneHelp.isVisible); assertTrue(nameHelp.isVisible)
        setSettingVisible(zone, true)
        assertTrue(zoneHelp.isVisible)
        val late = JTextField()
        form.addRow(JLabel("Late row"), late)
        assertTrue((late.getClientProperty("settingsRowHelp") as SettingHelpCell).isVisible)
        SettingsHelp.detail(name, "Name this tracker, for example Daily work.")
        assertTrue("Daily work" in nameHelp.text)
        form.enableFields(false)
        assertTrue(nameHelp.isEnabled)
        category.helpButton.doClick()
        assertTrue(form.components.filterIsInstance<SettingHelpCell>().none { it.isVisible })
        assertEquals("Daily", name.text)
    }

    @Test fun nestedFormsShareHelpVisibilityButNestedGroupsKeepTheirOwnToggle() = SwingUtilities.invokeAndWait {
        val nestedForm = SettingsForm().apply { addRow(JLabel("Name"), JTextField()) }
        val nestedGroup = SettingsCategory("Nested", JTextField())
        val form = SettingsForm().apply { addBlock(nestedForm); addCategory(nestedGroup) }
        val group = SettingsCategory("Outer", form)
        group.helpButton.doClick()
        assertTrue(nestedForm.showingHelp)
        assertFalse(nestedGroup.content.showingHelp)
        nestedGroup.helpButton.doClick()
        group.helpButton.doClick()
        assertFalse(nestedForm.showingHelp)
        assertTrue(nestedGroup.content.showingHelp)
    }

    @Test fun editableSettingsAndLabelsHavePurposeTooltipsIncludingNestedEditors() = SwingUtilities.invokeAndWait {
        val providers = ProviderSettingsPanel({}, {})
        val analytics = AnalyticsSettingsPanel { UsageSnapshot() }
        analytics.use {
            val roots = listOf(providers, providers.advancedPanel, analytics, analytics.requestSettings, PaletteEditor {})
            roots.forEach { root ->
                controls(root).filter { it is JTextField || it is JCheckBox || it is JComboBox<*> ||
                    it is JSpinner || it is JButton || (it is JTextArea && it.isEditable) }.forEach { control ->
                    assertFalse(control.toolTipText.isNullOrBlank(), "Missing tooltip: ${control.javaClass.simpleName}")
                    assertFalse(control.accessibleContext.accessibleDescription.isNullOrBlank())
                    assertFalse(control.toolTipText.startsWith("Configure ."))
                }
                controls(root).filterIsInstance<JLabel>().filter { it.getClientProperty("settingsRow") != null }
                    .forEach { assertFalse(it.toolTipText.isNullOrBlank(), it.text) }
            }
        }
    }

    @Test fun accountModelReplacementExposesOnlyTheDestinationSchemeToSynchronousReaders() = SwingUtilities.invokeAndWait {
        AnalyticsSettingsPanel { UsageSnapshot() }.use { panel ->
            var expected = QuotaPlanProfile.CODEX_WEEKLY
            val observed = mutableListOf<QuotaPlanProfile>()
            panel.planProfile.addPropertyChangeListener("model") {
                val options = panel.options() // Same reader used by isModified and capability previews.
                assertEquals(expected, options.planProfile)
                observed.add(options.planProfile)
            }
            panel.planProfile.addActionListener { assertNotNull(panel.options().planProfile) }
            val accounts = listOf(
                UsageVendor.CODEX to AnalyticsDisplayOptions(planProfile = QuotaPlanProfile.CODEX_WEEKLY_AND_FIVE_HOUR, weeklyQuotaLabel = "Personal"),
                UsageVendor.CLAUDE to AnalyticsDisplayOptions(planProfile = QuotaPlanProfile.CLAUDE_WEEKLY, weeklyQuotaLabel = "Work"),
                UsageVendor.ANTIGRAVITY to AnalyticsDisplayOptions(planProfile = QuotaPlanProfile.ANTIGRAVITY_REPORTED, weeklyQuotaLabel = "Other"),
            )
            repeat(3) {
                accounts.forEach { (vendor, options) ->
                    expected = options.planProfile
                    panel.account(vendor, options)
                    assertEquals(options, panel.options())
                    assertFalse(panel.isUpdating)
                }
            }
            assertEquals(9, observed.size)
        }
    }

    @Test fun updateGuardRecoversAfterAnExternalModelListenerThrows() = SwingUtilities.invokeAndWait {
        AnalyticsSettingsPanel { UsageSnapshot() }.use { panel ->
            val listener = java.beans.PropertyChangeListener { throw IllegalStateException("Synthetic callback failure") }
            panel.planProfile.addPropertyChangeListener("model", listener)
            assertFailsWith<IllegalStateException> {
                panel.account(UsageVendor.CLAUDE, AnalyticsDisplayOptions(planProfile = QuotaPlanProfile.CLAUDE_WEEKLY))
            }
            assertFalse(panel.isUpdating)
            assertEquals(QuotaPlanProfile.CLAUDE_WEEKLY, panel.options().planProfile)
            panel.planProfile.removePropertyChangeListener("model", listener)
            val options = AnalyticsDisplayOptions(planProfile = QuotaPlanProfile.CODEX_WEEKLY_AND_FIVE_HOUR)
            panel.account(UsageVendor.CODEX, options)
            assertEquals(options, panel.options())
            assertFalse(panel.isUpdating)
        }
    }

    @Test fun emptySelectionAndProviderTextCallbacksKeepTheLastVerifiedScheme() {
        lateinit var analytics: AnalyticsSettingsPanel
        lateinit var providers: ProviderSettingsPanel
        val observed = mutableListOf<QuotaPlanProfile>()
        SwingUtilities.invokeAndWait {
            analytics = AnalyticsSettingsPanel { UsageSnapshot() }
            analytics.account(UsageVendor.CODEX, AnalyticsDisplayOptions(planProfile = QuotaPlanProfile.CODEX_WEEKLY_AND_FIVE_HOUR))
            analytics.planProfile.selectedItem = null
            assertEquals(QuotaPlanProfile.CODEX_WEEKLY_AND_FIVE_HOUR, analytics.options().planProfile)
            providers = ProviderSettingsPanel({ observed.add(analytics.options().planProfile) }, {})
            val prefix = input(providers, "Widget prefix") as JTextField
            prefix.text = "draft"
        }
        SwingUtilities.invokeAndWait {
            val prefix = input(providers, "Widget prefix") as JTextField
            prefix.document.remove(0, 2)
        }
        SwingUtilities.invokeAndWait {
            val prefix = input(providers, "Widget prefix") as JTextField
            prefix.document.remove(0, prefix.document.length)
        }
        SwingUtilities.invokeAndWait {
            assertEquals(3, observed.size)
            assertTrue(observed.all { it == QuotaPlanProfile.CODEX_WEEKLY_AND_FIVE_HOUR })
            val settings = UsageSettings()
            settings.update(emptyList(), TrackerDefinition.defaults(), analyticsDisplay = analytics.options())
            assertEquals(QuotaPlanProfile.CODEX_WEEKLY_AND_FIVE_HOUR, settings.analyticsDisplay.planProfile)
            analytics.close()
        }
    }
}
