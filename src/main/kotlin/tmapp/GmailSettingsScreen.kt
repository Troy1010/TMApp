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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal class GmailSettingsScreen @Inject constructor(
    private val notifications: BroadStatusNotifications
) {
    private val hasGmailClientId = notifications.initialState.hasGmailClientId
    private var accounts by mutableStateOf(notifications.gmailAccounts)
    private var calendarAuthorizedAccounts by mutableStateOf(notifications.calendarAuthorizedAccounts)
    private var isBusy by mutableStateOf(false)
    private var statusMessage by mutableStateOf<String?>(null)

    @Composable
    fun Content() {
        val scope = rememberCoroutineScope()
        LaunchedEffect(this) {
            while (isActive) {
                accounts = notifications.gmailAccounts
                calendarAuthorizedAccounts = notifications.calendarAuthorizedAccounts
                delay(1500)
            }
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Google accounts", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Connect the Google accounts TMApp should check for job application replies. Grant Calendar read-only access on any account whose upcoming events should appear in Broad Status.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Enable Gmail API and Google Calendar API in the same Google Cloud project. Add the calendar.readonly scope under Google Auth Platform → Data Access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!hasGmailClientId) {
                        Text(
                            "Set TMAPP_GMAIL_CLIENT_ID in gmail-client-secret.env in the TMApp folder, then restart TMApp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider()
                    if (accounts.isEmpty()) {
                        Text("No Gmail accounts connected.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        accounts.forEach { accountEmail ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    SelectionContainer {
                                        Text(accountEmail, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    Text(
                                        if (calendarAuthorizedAccounts.any { it.equals(accountEmail, ignoreCase = true) })
                                            "Calendar read-only access enabled"
                                        else "Calendar access needs authorization",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                DisableSelection {
                                    if (hasGmailClientId) {
                                        TextButton(
                                            onClick = {
                                                isBusy = true
                                                statusMessage = "Select $accountEmail in Google sign-in to grant Calendar access."
                                                scope.launch {
                                                    try {
                                                        val authorizedEmail = withContext(Dispatchers.IO) {
                                                            notifications.connectGmail(accountEmail)
                                                        }
                                                        accounts = notifications.gmailAccounts
                                                        calendarAuthorizedAccounts = notifications.calendarAuthorizedAccounts
                                                        notifications.markReplyCheckPending()
                                                        notifications.markCalendarCheckPending()
                                                        statusMessage = "$authorizedEmail authorized for read-only Calendar access."
                                                    } catch (e: Exception) {
                                                        statusMessage = e.message ?: "Calendar authorization failed."
                                                    } finally {
                                                        isBusy = false
                                                    }
                                                }
                                            },
                                            enabled = !isBusy
                                        ) {
                                            Text(if (calendarAuthorizedAccounts.any { it.equals(accountEmail, ignoreCase = true) })
                                                "Reauthorize Calendar" else "Authorize Calendar")
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            notifications.disconnectGmail(accountEmail)
                                            accounts = notifications.gmailAccounts
                                            calendarAuthorizedAccounts = notifications.calendarAuthorizedAccounts
                                            statusMessage = "$accountEmail disconnected."
                                            if (notifications.gmailConnected) {
                                                notifications.markReplyCheckPending()
                                                notifications.markCalendarCheckPending()
                                            }
                                        },
                                        enabled = !isBusy
                                    ) { Text("Disconnect") }
                                }
                            }
                        }
                    }
                    statusMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        DisableSelection {
                            Button(
                                onClick = {
                                    isBusy = true
                                    statusMessage = "Waiting for Google sign-in…"
                                    scope.launch {
                                        try {
                                            val accountEmail = withContext(Dispatchers.IO) { notifications.connectGmail() }
                                            accounts = notifications.gmailAccounts
                                            calendarAuthorizedAccounts = notifications.calendarAuthorizedAccounts
                                            notifications.markReplyCheckPending()
                                            notifications.markCalendarCheckPending()
                                            statusMessage = "$accountEmail connected. TMApp will check Gmail and Calendar shortly."
                                        } catch (e: Exception) {
                                            statusMessage = e.message ?: "Gmail connection failed."
                                        } finally {
                                            isBusy = false
                                        }
                                    }
                                },
                                enabled = !isBusy && hasGmailClientId
                            ) {
                                Text(if (isBusy) "Connecting…" else if (accounts.isEmpty()) "Connect Gmail" else "Add Gmail account")
                            }
                        }
                    }
                    if (isBusy) {
                        Text("Complete sign-in in the browser, then return to TMApp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
