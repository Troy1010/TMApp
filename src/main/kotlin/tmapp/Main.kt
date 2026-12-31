package tmapp

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/** Register additional task tabs here as the workspace grows. */
interface TaskTab {
    val title: String
    @Composable fun Content()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Workspace() {
    val tasks = remember { listOf(JobSearchTab(), AutomationTab()) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val stateHolder = rememberSaveableStateHolder()
    SelectionContainer {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                TopAppBar(
                    title = { Text("TMApp") },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ScrollableTabRow(
                    selectedTabIndex = selected,
                    edgePadding = 16.dp,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    tasks.forEachIndexed { index, task ->
                        Tab(selected = selected == index, onClick = { selected = index },
                            text = { Text(task.title) })
                    }
                }
                stateHolder.SaveableStateProvider(selected) {
                    tasks[selected].Content()
                }
            }
        }
    }
}

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "TMApp",
        state = rememberWindowState(width = 1000.dp, height = 740.dp)
    ) {
        LaunchedEffect(window) { DarkTitleBar.apply(window) }
        BudgetValueTheme.Apply { Workspace() }
    }
}
