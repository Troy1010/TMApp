package tmapp

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.prefs.Preferences

class AutomationTab : TaskTab {
    override val title = "Automation"
    private val prefs = Preferences.userNodeForPackage(AutomationTab::class.java)

    @Composable
    override fun Content() {
        var executable by rememberSaveable { mutableStateOf(prefs.get("ahkExe", "C:\\Program Files\\AutoHotkey\\AutoHotkeyU64.exe")) }
        var script by rememberSaveable { mutableStateOf(prefs.get("ahkScript", "")) }
        var message by remember { mutableStateOf<String?>(null) }

        fun save() {
            prefs.put("ahkExe", executable.trim())
            prefs.put("ahkScript", script.trim())
        }

        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Automation", style = MaterialTheme.typography.headlineMedium)
            Text("Run a trusted AutoHotkey script when you need it.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("AutoHotkey", style = MaterialTheme.typography.titleLarge)
                    PathField("Executable", executable, { executable = it })
                    PathField("Script (.ahk)", script, { script = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { save(); message = "Paths saved." }) { Text("Save paths") }
                        Button(onClick = {
                            val exe = File(executable.trim())
                            val ahk = File(script.trim())
                            if (!exe.isFile || !ahk.isFile || !ahk.extension.equals("ahk", true)) {
                                message = "Choose an existing AutoHotkey executable and .ahk script first."
                            } else {
                                try {
                                    ProcessBuilder(exe.absolutePath, ahk.absolutePath).directory(ahk.parentFile).start()
                                    save()
                                } catch (e: Exception) {
                                    message = "Could not launch script: ${e.message}"
                                }
                            }
                        }) { Text("Launch script") }
                    }
                }
            }
        }
        message?.let {
            AlertDialog(onDismissRequest = { message = null }, title = { Text("Automation") },
                text = { Text(it) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } })
        }
    }

    @Composable
    private fun PathField(label: String, value: String, onChange: (String) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(value, onChange, Modifier.weight(1f), label = { Text(label) }, singleLine = true)
            OutlinedButton(onClick = {
                val dialog = FileDialog(null as Frame?, "Select $label", FileDialog.LOAD)
                val current = File(value)
                if (current.isFile) {
                    dialog.directory = current.parent
                    dialog.file = current.name
                }
                dialog.isVisible = true
                dialog.file?.let { onChange(File(dialog.directory, it).absolutePath) }
                dialog.dispose()
            }) { Text("Browse") }
        }
    }
}
