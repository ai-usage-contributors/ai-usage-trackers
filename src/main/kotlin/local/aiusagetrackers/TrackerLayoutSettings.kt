package local.aiusagetrackers

import com.intellij.ui.JBColor
import java.awt.BorderLayout
import javax.swing.BoxLayout
import javax.swing.JCheckBox
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextField
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

internal class TrackerLayoutSettings(
    initiallyShowLegend: Boolean = true,
    private val saveLegend: (Boolean) -> Unit = {},
    private val changed: () -> Unit,
) {
    private data class InvalidDraft(val text: String, val message: String)

    private val checks = TrackerComponent.entries.associateWith { JCheckBox(it.caption) }
    private val label = checks.getValue(TrackerComponent.LABEL)
    val weekly: JCheckBox get() = checks.getValue(TrackerComponent.WEEKLY)
    val fiveHour: JCheckBox get() = checks.getValue(TrackerComponent.FIVE_HOUR)
    private val list = JPanel().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS) }
    val field = JTextField(22)
    private val error = JLabel().apply { foreground = JBColor.RED }
    private val invalid = mutableMapOf<String, InvalidDraft>()
    private val editor = JPanel(BorderLayout(0, 4))
    private val orderEditor = TrackerComponentOrder(::move)
    private val legend = JCheckBox("Show component legend", initiallyShowLegend)
    private val badges = TrackerComponent.entries.associateWith { component ->
        val badge = TrackerComponentBadge.forComponent(component)
        JLabel(badge).apply {
            accessibleContext.accessibleName = "${component.caption}, ${badge.code}"
            SettingsHelp.attach(this, component.caption)
        }
    }
    private var trackerId = ""
    private var settings = TrackerLayout(TrackerComponent.entries, emptyMap())
    private var advanced = false
    private var updating = false
    private var labelSelected = true
    private var active = emptyList<TrackerComponent>()

    private val references = TrackerComponent.entries.associateWith { component ->
        val check = checks.getValue(component)
        val reference = JLabel().apply { foreground = JBColor.namedColor("Label.disabledForeground", JBColor.GRAY) }
        list.add(JPanel(BorderLayout(6, 0)).apply {
            add(badges.getValue(component), BorderLayout.WEST)
            add(check, BorderLayout.CENTER)
            add(reference, BorderLayout.EAST)
        })
        check.addActionListener {
            if (component == TrackerComponent.LABEL) labelSelected = check.isSelected
            changed()
        }
        reference
    }

    init {
        SettingsHelp.attach(legend, "Match component names and draggable values using colored badges with text. This setting applies to all trackers in this editor.")
        legend.addActionListener {
            updateLegend()
            saveLegend(legend.isSelected)
        }
        updateLegend()
        val help = "Use each checked component reference once. Spaces and separators appear as typed."
        editor.add(field, BorderLayout.CENTER)
        editor.add(error, BorderLayout.SOUTH)
        SettingsHelp.attach(editor, help)
        field.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = expressionChanged()
            override fun removeUpdate(e: DocumentEvent) = expressionChanged()
            override fun changedUpdate(e: DocumentEvent) = expressionChanged()
        })
    }

    fun addRows(form: SettingsForm) {
        SettingsHelp.attach(list, "Choose which components appear in the status bar.")
        SettingsHelp.detail(list, "Tick the components to show. Use Component order to arrange them, or use the references in Layout when advanced mode is enabled.")
        form.addRow(JLabel("Components"), list)
        form.addRow(JLabel("Component order"), orderEditor)
        form.addRow(JLabel("Legend"), legend)
        val layoutLabel = JLabel("Layout")
        form.addRow(layoutLabel, editor)
        layoutLabel.labelFor = field
    }

    fun load(tracker: TrackerDefinition) {
        orderEditor.cancelDrag()
        trackerId = tracker.id
        settings = TrackerLayout.of(tracker)
        labelSelected = !tracker.legacyLabelHidden()
        checks.getValue(TrackerComponent.TOKENS).isSelected = tracker.showTokenCount
        weekly.isSelected = tracker.showPercentUsed
        fiveHour.isSelected = tracker.showFiveHourPercentUsed
    }

    fun configure(advanced: Boolean, labelAvailable: Boolean, weeklyAvailable: Boolean, fiveHourAvailable: Boolean) {
        this.advanced = advanced
        if (advanced) orderEditor.cancelDrag()
        label.isEnabled = labelAvailable
        label.isSelected = labelAvailable && labelSelected
        weekly.isEnabled = weeklyAvailable
        fiveHour.parent.isVisible = fiveHourAvailable
        active = TrackerComponent.entries.filter { component ->
            val check = checks.getValue(component)
            check.isSelected && check.isEnabled && check.parent.isVisible
        }
        redraw()
    }

    fun showOrderValues(texts: Map<TrackerComponent, String?>, prefix: String = "") {
        if (!advanced) orderEditor.showValues(settings.order.filter { it in active }, texts, settings, prefix)
    }

    fun applyTo(tracker: TrackerDefinition): TrackerDefinition {
        val hideLabel = !labelSelected
        val order = settings.orderKey()
        val separators = settings.separatorKey()
        val legacy = TrackerLayout.of(tracker)
        val changedLayout = order != legacy.orderKey() || separators != legacy.separatorKey() ||
            hideLabel != tracker.legacyLabelHidden()
        return tracker.copy(
            hideLabel = hideLabel,
            showTokenCount = checks.getValue(TrackerComponent.TOKENS).isSelected,
            showPercentUsed = weekly.isSelected,
            showFiveHourPercentUsed = fiveHour.isSelected,
            trackerLayoutOrder = if (changedLayout) order else tracker.trackerLayoutOrder,
            trackerLayoutSeparators = separators,
        )
    }

    fun validationError(id: String): String? = if (advanced) invalid[id]?.message else null

    fun resetDrafts() = invalid.clear()

    private fun move(source: TrackerComponent, index: Int) {
        val reordered = settings.order.filter { it in active }.toMutableList()
        reordered.remove(source)
        reordered.add(index, source)
        val visible = reordered.iterator()
        settings = TrackerLayout(settings.order.map { if (it in active) visible.next() else it }, settings.separators)
        changed()
    }

    private fun redraw() {
        TrackerComponent.entries.forEach { component ->
            val reference = references.getValue(component)
            reference.text = active.indexOf(component).takeIf { advanced && it >= 0 }?.let { "$" + (it + 1) }.orEmpty()
            val baseHelp = when (component) {
                TrackerComponent.WEEKLY -> if (weekly.isEnabled) component.help else
                    "This account does not support estimated weekly token budgets."
                TrackerComponent.LABEL -> if (label.isEnabled) component.help else
                    "Enter Label text to make this component available."
                else -> component.help
            }
            SettingsHelp.attach(checks.getValue(component), listOf(baseHelp, reference.text).filter(String::isNotEmpty).joinToString(" "))
        }
        val fallback = if (label.isEnabled) label else checks.getValue(TrackerComponent.TOKENS)
        if (editor.isVisible != advanced) setSettingVisible(editor, advanced, fallback)
        if (orderEditor.isVisible == advanced) setSettingVisible(orderEditor, !advanced, fallback)
        if (legend.isVisible == advanced) setSettingVisible(legend, !advanced, fallback)
        updateLegend()
        val pending = invalid[trackerId]
        error.text = pending?.message.orEmpty()
        error.isVisible = pending != null
        val expression = pending?.text ?: settings.expression(active)
        if (field.text != expression) {
            updating = true
            try {
                field.text = expression
            } finally {
                updating = false
            }
        }
        list.revalidate()
        list.repaint()
    }

    private fun updateLegend() {
        val visible = !advanced && legend.isSelected
        badges.values.forEach { it.isVisible = visible }
        orderEditor.setLegendVisible(visible)
    }

    private fun expressionChanged() {
        if (updating || !advanced) return
        val input = field.text
        val result = runCatching { settings.replaceActive(active, input) }
        result.onSuccess {
            settings = it
            invalid.remove(trackerId)
        }.onFailure {
            invalid[trackerId] = InvalidDraft(input, it.message.orEmpty())
        }
        // Document notifications cannot rewrite the field synchronously.
        val editedTracker = trackerId
        SwingUtilities.invokeLater { if (trackerId == editedTracker) changed() }
    }
}
