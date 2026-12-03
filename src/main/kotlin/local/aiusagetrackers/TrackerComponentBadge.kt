package local.aiusagetrackers

import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.Color
import java.awt.Component
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.Icon

/** The letters and colors identify component types independently of their display positions. */
internal class TrackerComponentBadge private constructor(val code: String, light: Int, dark: Int) : Icon {
    private val background = JBColor(Color(light), Color(dark))

    override fun getIconWidth(): Int = JBUI.scale(23)

    override fun getIconHeight(): Int = JBUI.scale(16)

    override fun paintIcon(c: Component?, graphics: Graphics, x: Int, y: Int) {
        val g = graphics.create() as Graphics2D
        try {
            val arc = JBUI.scale(5)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.color = background
            g.fillRoundRect(x, y, iconWidth, iconHeight, arc, arc)
            g.color = FOREGROUND
            g.font = (c?.font ?: g.font).deriveFont(Font.BOLD, JBUI.scale(11).toFloat())
            val metrics = g.fontMetrics
            val baseline = y + (iconHeight - metrics.ascent - metrics.descent) / 2 + metrics.ascent
            g.drawString(code, x + (iconWidth - metrics.stringWidth(code)) / 2, baseline)
        } finally {
            g.dispose()
        }
    }

    companion object {
        private val FOREGROUND = JBColor(Color.WHITE, Color.BLACK)
        private val badges = mapOf(
            TrackerComponent.LABEL to TrackerComponentBadge("L", 0x006AA3, 0x56B4E9),
            TrackerComponent.TOKENS to TrackerComponentBadge("T", 0xA45100, 0xE69F00),
            TrackerComponent.WEEKLY to TrackerComponentBadge("W", 0x007758, 0x40CEA7),
            TrackerComponent.FIVE_HOUR to TrackerComponentBadge("5h", 0x98567D, 0xDF93BF),
        )

        fun forComponent(component: TrackerComponent): TrackerComponentBadge = badges.getValue(component)
    }
}
