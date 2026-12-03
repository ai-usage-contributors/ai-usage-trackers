package local.aiusagetrackers

import com.intellij.openapi.wm.IdeGlassPane
import com.intellij.util.ui.JBUI
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsConfiguration
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.font.FontRenderContext
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.text.AttributedString
import java.text.BreakIterator
import java.util.Locale
import javax.swing.JButton
import javax.swing.SwingUtilities
import kotlin.math.ceil

/** A fresh button can also be used in the chooser without reparenting the ribbon's button. */
internal class RibbonValueButton(
    val value: StatusValue,
    font: Font,
    val theme: Color,
    private val ribbonGesture: Boolean,
    private val initialGraphicsConfiguration: GraphicsConfiguration? = null,
    action: () -> Unit,
) : JButton(), IdeGlassPane.TopComponent {
    private var prefix = ""
    private var layoutFont: Font? = null
    private var layoutContext: FontRenderContext? = null
    private val naturalLines = mutableMapOf<String, Line>()
    private var fitted: FittedLine? = null

    internal data class Line(val text: String, val layout: TextLayout?) {
        private val left = minOf(0.0, layout?.bounds?.minX ?: 0.0)
        val width: Int = ceil(maxOf(layout?.advance?.toDouble() ?: 0.0, layout?.bounds?.maxX ?: 0.0) - left).toInt()

        fun draw(graphics: Graphics2D, x: Int, y: Float) {
            layout?.draw(graphics, x - left.toFloat(), y)
        }
    }

    private data class FittedLine(val available: Int, val line: Line)

    override fun createToolTip(): javax.swing.JToolTip = super.createToolTip().apply {
        putClientProperty("html.disable", true)
    }
    init {
        this.font = font
        isOpaque = false
        isContentAreaFilled = false
        border = JBUI.Borders.empty(0, 1)
        horizontalAlignment = LEADING
        getAccessibleContext().accessibleName = value.accessibleText
        toolTipText = value.accessibleText
        putClientProperty("html.disable", true)
        addActionListener { action() }
        render()
    }

    override fun canBePreprocessed(e: MouseEvent): Boolean =
        !ribbonGesture || (e !is MouseWheelEvent && !SwingUtilities.isLeftMouseButton(e))
    fun measuredWidth(prefix: String = ""): Int = naturalLine(prefix).width + insets.left + insets.right

    override fun getPreferredSize(): Dimension = Dimension(
        measuredWidth(prefix), getFontMetrics(font).height + insets.top + insets.bottom
    )

    fun render(prefix: String = "") {
        if (this.prefix == prefix) return
        this.prefix = prefix
        fitted = null
        revalidate()
        repaint()
    }

    private fun naturalLine(prefix: String): Line {
        val metricsContext = getFontMetrics(font).fontRenderContext
        val context = (graphicsConfiguration ?: initialGraphicsConfiguration)?.let {
            FontRenderContext(it.defaultTransform, metricsContext.antiAliasingHint, metricsContext.fractionalMetricsHint)
        } ?: metricsContext
        if (layoutFont != font || layoutContext != context) {
            layoutFont = font
            layoutContext = context
            naturalLines.clear()
            fitted = null
        }
        return naturalLines.getOrPut(prefix) { createLine(fragments(prefix), context) }
    }

    private fun fragments(prefix: String) = WidgetAppearance.fragments(value, theme, prefix).map {
        it.copy(text = it.text.replace(LINE_BREAK, " "))
    }

    internal fun visibleLine(): Line {
        val natural = naturalLine(prefix)
        val available = width - insets.left - insets.right
        if (natural.width <= available) return natural
        fitted?.takeIf { it.available == available }?.let { return it.line }
        return fit(natural.text, available).also { fitted = FittedLine(available, it) }
    }

    private fun fit(text: String, available: Int): Line {
        val context = checkNotNull(layoutContext)
        val ellipsis = WidgetAppearance.Fragment("…", value.palette?.let { UsagePalette.parse(it).neutral })
        val minimum = createLine(listOf(ellipsis), context)
        if (available < minimum.width) return Line("", null)
        val source = fragments(prefix)
        val breaks = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        var end = breaks.last()
        while (end > 0) {
            end = breaks.previous()
            var remaining = end
            val clipped = source.mapNotNull { fragment ->
                val part = fragment.text.take(remaining)
                remaining -= part.length
                fragment.copy(text = part).takeIf { part.isNotEmpty() }
            }
            val line = createLine(clipped + ellipsis, context)
            if (line.width <= available) return line
        }
        return minimum
    }

    private fun createLine(fragments: List<WidgetAppearance.Fragment>, context: FontRenderContext): Line {
        val text = fragments.joinToString("") { it.text }
        if (text.isEmpty()) return Line(text, null)
        val attributed = AttributedString(text)
        attributed.addAttribute(TextAttribute.FONT, font)
        var start = 0
        for ((content, color) in fragments) {
            val end = start + content.length
            if (end > start) attributed.addAttribute(TextAttribute.FOREGROUND, color ?: theme, start, end)
            start = end
        }
        return Line(text, TextLayout(attributed.iterator, context))
    }

    override fun paintComponent(graphics: Graphics) {
        super.paintComponent(graphics)
        val line = visibleLine()
        val metrics = getFontMetrics(font)
        val baseline = insets.top + (height - insets.top - insets.bottom - metrics.height) / 2 + metrics.ascent
        val x = if (componentOrientation.isLeftToRight) insets.left else width - insets.right - line.width
        val copy = graphics.create() as Graphics2D
        try {
            copy.clipRect(insets.left, 0, width - insets.left - insets.right, height)
            line.draw(copy, x, baseline.toFloat())
        } finally {
            copy.dispose()
        }
    }

    private companion object {
        val LINE_BREAK = Regex("\\R")
    }
}
