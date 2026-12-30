package tmapp

import java.awt.Color
import javax.swing.UIManager
import javax.swing.plaf.ColorUIResource
import javax.swing.plaf.metal.DefaultMetalTheme
import javax.swing.plaf.metal.MetalLookAndFeel

/** Colors from Buva's styles.xml and colors.xml. */
object BudgetValueTheme {
    val background = Color(0x333333)
    val highlight = Color(0x111111)
    val primary = Color(0x2D882D)
    val primaryVariant = Color(0x55AA55)
    val secondary = Color(0x1B998C)
    val secondaryVariant = Color(0x5EC2B7)
    val foreground = Color.WHITE
    val onAccent = Color.BLACK
    val muted = Color(0xAAAAAA)
    val error = Color(0xEE0000)
    val warning = Color(0xE3F134)

    fun install() {
        fun ui(color: Color) = ColorUIResource(color)
        MetalLookAndFeel.setCurrentTheme(object : DefaultMetalTheme() {
            override fun getName() = "BudgetValue"
            override fun getPrimary1() = ui(primary)
            override fun getPrimary2() = ui(primaryVariant)
            override fun getPrimary3() = ui(highlight)
            override fun getSecondary1() = ui(Color(0x555555))
            override fun getSecondary2() = ui(background)
            override fun getSecondary3() = ui(background)
            override fun getControlTextColor() = ui(foreground)
            override fun getSystemTextColor() = ui(foreground)
            override fun getUserTextColor() = ui(foreground)
            override fun getWindowTitleForeground() = ui(foreground)
            override fun getWindowTitleBackground() = ui(highlight)
        })
        UIManager.setLookAndFeel(MetalLookAndFeel())
        val colors = mapOf(
            "Panel.background" to background,
            "Panel.foreground" to foreground,
            "Label.foreground" to foreground,
            "Label.disabledForeground" to muted,
            "Button.background" to primary,
            "Button.foreground" to onAccent,
            "Button.disabledText" to muted,
            "Button.select" to primaryVariant,
            "ToggleButton.background" to primary,
            "ToggleButton.foreground" to onAccent,
            "TabbedPane.background" to background,
            "TabbedPane.foreground" to foreground,
            "TabbedPane.selected" to primary,
            "TabbedPane.selectedForeground" to onAccent,
            "TabbedPane.contentAreaColor" to background,
            "TabbedPane.focus" to secondaryVariant,
            "TextField.background" to highlight,
            "TextField.foreground" to foreground,
            "TextField.caretForeground" to foreground,
            "TextField.selectionBackground" to secondary,
            "TextField.selectionForeground" to onAccent,
            "Viewport.background" to background,
            "ScrollPane.background" to background,
            "List.background" to highlight,
            "List.foreground" to foreground,
            "List.selectionBackground" to secondary,
            "List.selectionForeground" to onAccent,
            "OptionPane.background" to background,
            "OptionPane.messageForeground" to foreground,
            "FileChooser.background" to background,
            "Menu.background" to background,
            "Menu.foreground" to foreground,
            "MenuItem.background" to background,
            "MenuItem.foreground" to foreground,
            "ToolTip.background" to highlight,
            "ToolTip.foreground" to foreground
        )
        colors.forEach { (key, value) -> UIManager.put(key, ui(value)) }
    }
}
