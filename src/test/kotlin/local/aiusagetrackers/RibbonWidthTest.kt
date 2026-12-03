package local.aiusagetrackers

import com.intellij.util.ui.JBUI
import com.google.gson.JsonParser
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.GraphicsConfiguration
import java.awt.GraphicsDevice
import java.awt.Rectangle
import java.awt.geom.AffineTransform
import java.awt.image.ColorModel
import javax.swing.JPanel
import javax.swing.SwingUtilities
import kotlin.test.*

class RibbonWidthTest {
    @Test
    fun coloredTextFitsAtItsMeasuredWidthOnAFractionalScale() = SwingUtilities.invokeAndWait {
        val configuration = object : GraphicsConfiguration() {
            override fun getDefaultTransform(): AffineTransform = AffineTransform.getScaleInstance(1.5, 1.5)
            override fun getNormalizingTransform(): AffineTransform = AffineTransform()
            override fun getDevice(): GraphicsDevice = error("No physical display is required")
            override fun getColorModel(): ColorModel = ColorModel.getRGBdefault()
            override fun getColorModel(transparency: Int): ColorModel = colorModel
            override fun getBounds(): Rectangle = Rectangle()
        }
        val value = StatusValue("five-hour", "5h U", "16.3M|3%|21%", quotaColorEnabled = true, neutralRanges = listOf(5..5, 8..8))
        val button = RibbonValueButton(value, Font(Font.DIALOG, Font.PLAIN, 13), Color.BLACK, true, configuration) {}
        button.render("· ")
        button.size = button.preferredSize
        assertEquals("· 5h U: 16.3M|3%|21%", button.visibleLine().text)
        assertEquals(button.width - button.insets.left - button.insets.right, button.visibleLine().width)
        button.setSize(button.width - 15, button.height)
        assertTrue(button.visibleLine().text.endsWith("…"))
        assertEquals(value.accessibleText, button.accessibleContext.accessibleName)
    }

    @Test
    fun narrowStatusBarKeepsControlsOnOneRowAndReservesSpaceForInfo() = SwingUtilities.invokeAndWait {
        val label = JPanel().apply { preferredSize = Dimension(30, 18) }
        val pinned = JPanel().apply { preferredSize = Dimension(120, 18) }
        val ribbon = JPanel().apply { preferredSize = Dimension(80, 18) }
        val info = JPanel().apply { preferredSize = Dimension(22, 18) }
        val row = JPanel(StatusBarRow(ribbon, pinned, label, info))
        listOf(label, pinned, ribbon, info).forEach { row.add(it) }
        row.setSize(30 + 90 + 22 + 3 * JBUI.scale(2), 22)
        row.doLayout()
        assertEquals(0, ribbon.width)
        assertEquals(90, pinned.width)
        assertEquals(22, info.width)
        assertEquals(row.width, info.x + info.width)
        assertTrue(row.components.all { it.y == 2 })
    }

    private fun entry(id: String, text: String) = RibbonValueButton(
        StatusValue(id, "", text),
        Font(Font.MONOSPACED, Font.PLAIN, 12), Color.BLACK, true
    ) {}

    @Test
    fun expansionFitsTheWidestEntryInEveryModeAndRollbackRetainsConfiguredWidth() = SwingUtilities.invokeAndWait {
        for (mode in RibbonScrollMode.entries) UsageRibbon { 0 }.use { ribbon ->
            val wide = entry("wide", "1234567890".repeat(6))
            val short = entry("short", "1")
            ribbon.configure(80, 0, mode, expandToFit = true)
            ribbon.setEntries(listOf(wide, short))
            assertEquals(wide.measuredWidth(), ribbon.preferredSize.width)
            assertTrue(assertNotNull(ribbon.widthExpansionWarning).startsWith("The ribbon widened to fit a long value."))
            ribbon.size = ribbon.preferredSize; ribbon.doLayout()
            if (mode == RibbonScrollMode.VERTICAL_STEP) {
                assertTrue(wide.isVisible)
                assertEquals(wide.value.displayText(), wide.visibleLine().text)
                assertFalse(short.isVisible)
            }
            ribbon.configure(80, 0, mode, expandToFit = false)
            assertEquals(80, ribbon.preferredSize.width)
            assertNull(ribbon.widthExpansionWarning)
            ribbon.size = ribbon.preferredSize; ribbon.doLayout()
            if (mode == RibbonScrollMode.VERTICAL_STEP) assertTrue("…" in wide.visibleLine().text)

        }
    }

    @Test
    fun extensionRecalculatesWhenEntriesChangeAndDoesNotAlterTheSelectedEntry() = SwingUtilities.invokeAndWait {
        UsageRibbon { 0 }.use { ribbon ->
            ribbon.configure(80, 0, RibbonScrollMode.VERTICAL_STEP, expandToFit = true)
            ribbon.setEntries(listOf(entry("a", "1"), entry("b", "2".repeat(50))))
            ribbon.selectEntry("b")
            val previous = ribbon.preferredSize.width
            ribbon.setEntries(listOf(entry("a", "1"), entry("b", "2".repeat(80))))
            assertTrue(ribbon.preferredSize.width > previous)
            assertEquals("b", ribbon.selectedEntry)
            val expanded = ribbon.preferredSize.width
            ribbon.reserveChooserWidth(20)
            assertEquals(expanded + 20, ribbon.preferredSize.width)
            ribbon.reserveChooserWidth(10)
            assertEquals(expanded + 20, ribbon.preferredSize.width)
            ribbon.setEntries(listOf(entry("a", "1"), entry("b", "2")))
            assertNotNull(ribbon.widthExpansionWarning)
            assertEquals(expanded + 20, ribbon.preferredSize.width)
        }
    }

    @Test
    fun settingRoundTripsAndLegacyImportsDefaultOffAndRejectTheNewField() {
        val display = DisplayPreferences(ribbonWidth = 123, ribbonAutoExpand = true)
        val json = TrackerConfigurationJson.encode(TrackerConfiguration(TrackerDefinition.defaults(), display))
        assertEquals(display, TrackerConfigurationJson.decode(json).display)
        val settings = UsageSettings().apply { update(emptyList(), TrackerDefinition.defaults(), display) }
        assertEquals(display, UsageSettings().apply { loadState(settings.state) }.display)
        settings.update(settings.extraHomes, settings.trackers, settings.display.copy(ribbonAutoExpand = false))
        assertFalse(settings.display.ribbonAutoExpand); assertEquals(123, settings.display.ribbonWidth)
        val root = JsonParser.parseString(json).asJsonObject
        root.getAsJsonObject("display").remove("coloringEnabled")
        root.addProperty("version", 8)
        assertFailsWith<IllegalArgumentException> { TrackerConfigurationJson.decode(root.toString()) }
        root.addProperty("version", 11)
        root.getAsJsonObject("display").addProperty("ribbonAutoExpand", "true")
        assertFailsWith<IllegalArgumentException> { TrackerConfigurationJson.decode(root.toString()) }
    }
}
