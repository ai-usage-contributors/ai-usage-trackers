package local.aiusagetrackers

import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Point
import java.awt.event.ActionEvent
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.AbstractAction
import javax.swing.BoxLayout
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.KeyStroke
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.UIManager

internal class TrackerComponentOrder(
    private val move: (TrackerComponent, Int) -> Unit,
) : JBScrollPane() {
    private data class DropTarget(val index: Int, val x: Int)

    private var order = emptyList<TrackerComponent>()
    private var grabbed: TrackerComponent? = null
    private var pointer: Point? = null
    private var marker: DropTarget? = null
    private val edgeScroll = Timer(45) { scrollWhileDragging() }
    private val strip = object : JPanel() {
        override fun paintChildren(graphics: Graphics) {
            super.paintChildren(graphics)
            paintFeedback(graphics)
        }
    }.apply {
        layout = BoxLayout(this, BoxLayout.X_AXIS)
        border = JBUI.Borders.empty(2)
    }
    private val empty = JLabel("Select a component to show it here.").apply {
        border = JBUI.Borders.empty(4, 8)
    }
    private val chips = TrackerComponent.entries.associateWith(::createChip)
    private val separators = TrackerComponent.entries.associateWith { plainLabel() }

    init {
        setViewportView(strip)
        verticalScrollBarPolicy = VERTICAL_SCROLLBAR_NEVER
        horizontalScrollBar.unitIncrement = JBUI.scale(18)
        SettingsHelp.attach(this, "Drag the displayed values to arrange their left-to-right order in the status bar.")
        SettingsHelp.detail(this, "Drag a value to the insertion line, or focus it and press Alt+Left or Alt+Right. The values come from the selected tracker's collected usage. A dash means the value is unavailable.")
        strip.add(empty)
    }

    // Reserve room for overflow without shrinking the values or shifting rows below.
    override fun getPreferredSize(): Dimension = Dimension(
        JBUI.scale(240), strip.preferredSize.height + horizontalScrollBar.preferredSize.height + insets.top + insets.bottom,
    )

    fun showValues(visible: List<TrackerComponent>, texts: Map<TrackerComponent, String?>, layout: TrackerLayout, prefix: String) {
        if (order != visible) {
            val focused = order.firstOrNull { chips.getValue(it).isFocusOwner }
            cancelDrag()
            order = visible
            strip.removeAll()
            if (order.isEmpty()) strip.add(empty)
            order.forEachIndexed { index, component ->
                if (index > 0) strip.add(separators.getValue(component))
                strip.add(chips.getValue(component))
            }
            if (focused != null && focused in order) focusValue(focused)
        }
        val firstMetric = order.firstOrNull { it != TrackerComponent.LABEL }
        order.forEachIndexed { index, component ->
            val chip = chips.getValue(component)
            val text = texts[component]
            chip.text = (if (component == firstMetric) prefix else "") + (text ?: "—")
            chip.accessibleContext.accessibleName = "${component.caption}: ${chip.text}"
            chip.isFocusable = order.size > 1
            chip.cursor = Cursor.getPredefinedCursor(if (chip.isFocusable) Cursor.MOVE_CURSOR else Cursor.DEFAULT_CURSOR)
            SettingsHelp.attach(chip, if (text == null || text.endsWith("—") && component != TrackerComponent.LABEL)
                "${component.caption}. Value unavailable." else component.caption)
            if (index > 0) separators.getValue(component).text = layout.separator(component, order.first(), index, custom = false)
        }
        strip.revalidate()
        strip.repaint()
    }

    fun setLegendVisible(visible: Boolean) {
        chips.forEach { (component, chip) ->
            chip.icon = if (visible) TrackerComponentBadge.forComponent(component) else null
        }
    }

    fun cancelDrag() {
        edgeScroll.stop()
        grabbed = null
        pointer = null
        marker = null
        strip.repaint()
    }

    override fun removeNotify() {
        cancelDrag()
        super.removeNotify()
    }

    private fun createChip(component: TrackerComponent): JLabel = plainLabel().apply {
        border = JBUI.Borders.empty(4, 8)
        iconTextGap = JBUI.scale(5)
        isOpaque = true
        background = JBColor.namedColor("Button.background", JBColor.PanelBackground)
        addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent) {
                revealValue(this@apply)
                strip.repaint()
            }
            override fun focusLost(e: FocusEvent) = strip.repaint()
        })
        val drag = object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                if (order.size < 2 || !SwingUtilities.isLeftMouseButton(e)) return
                requestFocusInWindow()
                grabbed = component
                strip.repaint()
            }

            override fun mouseDragged(e: MouseEvent) {
                if (grabbed != component) return
                pointer = SwingUtilities.convertPoint(e.component, e.point, viewport)
                scrollWhileDragging()
                if (!edgeScroll.isRunning) edgeScroll.start()
            }

            override fun mouseReleased(e: MouseEvent) {
                if (grabbed != component || !SwingUtilities.isLeftMouseButton(e)) return
                val target = if (pointer != null) dropTarget(component, SwingUtilities.convertPoint(e.component, e.point, viewport)) else null
                cancelDrag()
                if (target != null) move(component, target.index)
            }
        }
        addMouseListener(drag)
        addMouseMotionListener(drag)
        for ((keyCode, delta) in listOf(KeyEvent.VK_LEFT to -1, KeyEvent.VK_RIGHT to 1)) {
            val action = "moveComponent$delta"
            inputMap.put(KeyStroke.getKeyStroke(keyCode, InputEvent.ALT_DOWN_MASK), action)
            actionMap.put(action, object : AbstractAction() {
                override fun actionPerformed(e: ActionEvent) {
                    val target = order.indexOf(component) + delta
                    if (target in order.indices) move(component, target)
                }
            })
        }
    }

    private fun plainLabel() = JLabel().apply { putClientProperty("html.disable", true) }

    private fun focusValue(component: TrackerComponent) {
        SwingUtilities.invokeLater {
            val chip = chips.getValue(component)
            if (isShowing && component in order && chip.requestFocusInWindow()) revealValue(chip)
        }
    }

    private fun revealValue(chip: JLabel) {
        val current = viewport.viewPosition.x
        val width = viewport.extentSize.width
        val left = chip.x
        val right = left + chip.width - width
        setScrollX(if (right > left) left else current.coerceIn(right.coerceAtLeast(0), left))
    }

    private fun setScrollX(x: Int) {
        val limit = (strip.width - viewport.extentSize.width).coerceAtLeast(0)
        viewport.viewPosition = Point(x.coerceIn(0, limit), 0)
    }

    private fun scrollWhileDragging() {
        val source = grabbed ?: return
        val point = pointer ?: return
        if (viewport.contains(point)) {
            val edge = JBUI.scale(22)
            val step = when {
                point.x < edge -> -horizontalScrollBar.unitIncrement
                point.x >= viewport.width - edge -> horizontalScrollBar.unitIncrement
                else -> 0
            }
            if (step != 0) setScrollX(viewport.viewPosition.x + step)
        }
        val target = dropTarget(source, point)
        if (marker != target) {
            marker = target
            strip.repaint()
        }
    }

    private fun dropTarget(source: TrackerComponent, point: Point): DropTarget? {
        if (!viewport.contains(point)) return null
        val x = point.x + viewport.viewPosition.x
        val bounds = order.map { chips.getValue(it).bounds }
        val gap = bounds.indexOfFirst { x < it.x + it.width / 2 }.let { if (it < 0) bounds.size else it }
        val from = order.indexOf(source)
        if (gap == from || gap == from + 1) return null
        val previous = bounds.getOrNull(gap - 1)
        val next = bounds.getOrNull(gap)
        val line = when {
            previous == null -> bounds.first().x
            next == null -> previous.x + previous.width
            else -> (previous.x + previous.width + next.x) / 2
        }
        return DropTarget(if (gap > from) gap - 1 else gap, line)
    }

    private fun paintFeedback(graphics: Graphics) {
        val overlay = graphics.create()
        try {
            overlay.color = UIManager.getColor("Component.focusColor") ?: JBColor.BLUE
            val outlined = grabbed ?: order.firstOrNull { chips.getValue(it).isFocusOwner }
            outlined?.let {
                val bounds = chips.getValue(it).bounds
                overlay.drawRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1)
            }
            marker?.let { overlay.fillRect(it.x - JBUI.scale(1), 0, JBUI.scale(3), strip.height) }
        } finally {
            overlay.dispose()
        }
    }
}
