package local.aiusagetrackers

import com.intellij.util.ui.JBUI
import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import java.awt.FlowLayout

/** Keeps all controls on a single row, shrinking them in the specified order. */
internal class StatusBarRow(private vararg val shrinkFirst: Component) : FlowLayout(LEADING, 0, 0) {
    override fun preferredLayoutSize(target: Container): Dimension = super.preferredLayoutSize(target).apply {
        width += JBUI.scale(2) * (target.components.count { it.isVisible } - 1).coerceAtLeast(0)
    }

    override fun layoutContainer(target: Container) {
        val children = target.components.filter { it.isVisible }
        if (children.isEmpty()) return
        val insets = target.insets
        val available = (target.width - insets.left - insets.right).coerceAtLeast(0)
        val height = (target.height - insets.top - insets.bottom).coerceAtLeast(0)
        val sizes = children.associateWith { it.preferredSize }
        val shrinkOrder = shrinkFirst.filter { it in sizes } + children.asReversed().filterNot { it in shrinkFirst }
        val lastWidth = sizes.getValue(shrinkOrder.last()).width
        val gapCount = children.size - 1
        val gap = if (gapCount == 0) 0 else minOf(JBUI.scale(2), (available - lastWidth).coerceAtLeast(0) / gapCount)
        var excess = (sizes.values.sumOf { it.width } + gap * gapCount - available).coerceAtLeast(0)
        for (child in shrinkOrder) {
            val size = sizes.getValue(child)
            val shrink = minOf(size.width, excess)
            size.width -= shrink
            excess -= shrink
        }

        var offset = 0
        for (child in children) {
            val size = sizes.getValue(child)
            val childHeight = minOf(size.height, height)
            val x = if (target.componentOrientation.isLeftToRight) insets.left + offset
            else target.width - insets.right - offset - size.width
            child.setBounds(x, insets.top + (height - childHeight) / 2, size.width, childHeight)
            offset += size.width + gap
        }
    }
}
