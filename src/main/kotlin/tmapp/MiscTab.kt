package tmapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import javax.inject.Inject

internal class MiscTab @Inject constructor(
    private val notifications: BroadStatusNotifications
) : TaskTab {
    override val title = "Misc"
    private var ignoredCalendarEvents by mutableStateOf(notifications.ignoredCalendarEvents)

    @Composable
    override fun Content() {
        LaunchedEffect(this) {
            ignoredCalendarEvents = notifications.ignoredCalendarEvents
        }
        Column(Modifier.fillMaxSize()) {
            ScrollableTabRow(
                selectedTabIndex = 0,
                edgePadding = 0.dp,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Tab(selected = true, onClick = {}, text = { Text("Ignored Calendar Events") })
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (ignoredCalendarEvents.isEmpty()) {
                    Text("No ignored calendar events.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ignoredCalendarEvents.sortedBy { it.event.startsAtEpochMillis }.forEach { ignored ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SelectionContainer(Modifier.weight(1f)) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(ignored.event.summary, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${ignored.event.accountEmail} · ${ignored.event.calendarName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            formatCalendarEventTime(ignored.event),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (ignored.event.location.isNotBlank()) {
                                            Text(
                                                ignored.event.location,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                DisableSelection {
                                    OutlinedButton(onClick = {
                                        notifications.unignoreCalendarEvent(ignored.event.key)
                                        ignoredCalendarEvents = notifications.ignoredCalendarEvents
                                    }) { Text("Unignore") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
