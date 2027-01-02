package tmapp

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject

internal data class UpcomingCalendarEvent(
    val id: String,
    val calendarId: String,
    val accountEmail: String,
    val calendarName: String,
    val summary: String,
    val startsAtEpochMillis: Long,
    val isAllDay: Boolean,
    val location: String
) {
    val key: String get() = "$accountEmail|$calendarId|$id"
}

internal data class IgnoredCalendarEvent(
    val event: UpcomingCalendarEvent,
    val ignoredAt: Long
)

internal data class CalendarEventScan(
    val events: List<UpcomingCalendarEvent>,
    val warning: String?
)

internal class GoogleCalendarService @Inject constructor(
    private val gmail: GmailService
) {
    fun findUpcomingEvents(): CalendarEventScan {
        val connectedAccounts = gmail.connectedAccounts
        if (connectedAccounts.isEmpty()) {
            return CalendarEventScan(emptyList(), "Connect a Google account in Settings to check its calendar.")
        }

        val authorized = gmail.calendarAuthorizedAccounts
        if (authorized.isEmpty()) {
            return CalendarEventScan(
                emptyList(),
                "Authorize Calendar access for a connected account in Settings to see upcoming events."
            )
        }

        val start = Instant.now()
        val end = start.plusSeconds(7 * 24 * 60 * 60L)
        val query = mapOf(
            "timeMin" to start.toString(),
            "timeMax" to end.toString(),
            "singleEvents" to "true",
            "orderBy" to "startTime",
            "maxResults" to "100"
        )
        val events = mutableListOf<UpcomingCalendarEvent>()
        val warnings = mutableListOf<String>()
        authorized.forEach { accountEmail ->
            val calendars = runCatching {
                JsonParser.parseString(gmail.fetchCalendarListJson(accountEmail)).asJsonObject
                    .getAsJsonArray("items")
                    ?.mapNotNull { element ->
                        val item = element.asJsonObject
                        val selected = item.get("selected")?.takeUnless { it.isJsonNull }?.asBoolean
                        if (selected == false) return@mapNotNull null
                        val id = item.get("id")?.takeUnless { it.isJsonNull }?.asString ?: return@mapNotNull null
                        val name = item.get("summary")?.takeUnless { it.isJsonNull }?.asString
                            ?.ifBlank { null } ?: "Untitled calendar"
                        CalendarReference(id, name)
                    }
                    .orEmpty()
                    .ifEmpty { listOf(CalendarReference("primary", "Primary")) }
            }.getOrElse {
                warnings += "Couldn't list $accountEmail calendars: ${it.message ?: "Calendar check failed."}"
                emptyList()
            }

            calendars.forEach { calendar ->
                runCatching {
                    JsonParser.parseString(gmail.fetchCalendarEventsJson(accountEmail, calendar.id, query)).asJsonObject
                        .getAsJsonArray("items")
                        ?.mapNotNull { item -> parseEvent(accountEmail, calendar, item.asJsonObject) }
                        .orEmpty()
                }.onSuccess(events::addAll)
                    .onFailure {
                        warnings += "Couldn't read ${calendar.name} calendar for $accountEmail: ${it.message ?: "Calendar check failed."}"
                    }
            }
        }
        return CalendarEventScan(
            events.sortedBy { it.startsAtEpochMillis },
            warnings.takeIf { it.isNotEmpty() }?.joinToString("\n")
        )
    }

    private data class CalendarReference(val id: String, val name: String)

    private fun parseEvent(accountEmail: String, calendar: CalendarReference, item: JsonObject): UpcomingCalendarEvent? {
        if (item.get("status")?.asString == "cancelled") return null
        val start = item.getAsJsonObject("start") ?: return null
        val dateTime = start.get("dateTime")?.takeUnless { it.isJsonNull }?.asString
        val allDayDate = start.get("date")?.takeUnless { it.isJsonNull }?.asString
        val allDay = dateTime == null
        val startsAt = when {
            dateTime != null -> OffsetDateTime.parse(dateTime).toInstant()
            allDayDate != null -> LocalDate.parse(allDayDate).atStartOfDay(ZoneId.systemDefault()).toInstant()
            else -> return null
        }
        val id = item.get("id")?.takeUnless { it.isJsonNull }?.asString ?: return null
        return UpcomingCalendarEvent(
            id = id,
            calendarId = calendar.id,
            accountEmail = accountEmail,
            calendarName = calendar.name,
            summary = item.get("summary")?.takeUnless { it.isJsonNull }?.asString?.ifBlank { null } ?: "Untitled event",
            startsAtEpochMillis = startsAt.toEpochMilli(),
            isAllDay = allDay,
            location = item.get("location")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
        )
    }
}
