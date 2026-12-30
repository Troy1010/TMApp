package tmapp

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import java.awt.Color
import java.awt.Window

/** Applies Windows' native dark caption when the OS supports it. */
object DarkTitleBar {
    fun apply(window: Window) {
        if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) return
        try {
            // The window must have a native peer before requesting its handle.
            if (!window.isDisplayable) window.addNotify()
            val hwnd = Native.getComponentPointer(window) ?: return
            val dwm = NativeLibrary.getInstance("dwmapi")
                .getFunction("DwmSetWindowAttribute", Function.ALT_CONVENTION)

            fun setAttribute(attribute: Int, value: Int): Int {
                val data = Memory(4)
                data.setInt(0, value)
                return dwm.invokeInt(arrayOf(hwnd, attribute, data, 4))
            }

            // Attribute 20 is supported on current Windows builds. Older builds used 19.
            if (setAttribute(20, 1) != 0) setAttribute(19, 1)

            // Windows 11 supports explicit caption and text colors (COLORREF format).
            fun colorRef(color: Color) = color.red or (color.green shl 8) or (color.blue shl 16)
            setAttribute(35, colorRef(BudgetValueTheme.highlight))
            setAttribute(36, colorRef(BudgetValueTheme.foreground))
        } catch (_: Exception) {
            // Keep the system title bar if the native API is unavailable.
        } catch (_: LinkageError) {
            // The native bridge may be unavailable on some JVM installations.
        }
    }
}
