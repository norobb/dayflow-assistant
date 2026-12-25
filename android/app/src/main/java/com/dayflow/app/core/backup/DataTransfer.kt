package com.dayflow.app.core.backup

import com.dayflow.app.data.local.ContextEntryEntity
import com.dayflow.app.data.local.EventEntity
import com.dayflow.app.data.local.ReminderEntity
import com.dayflow.app.data.local.TaskEntity
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class BackupData(
    val events: List<EventEntity> = emptyList(),
    val tasks: List<TaskEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val context: List<ContextEntryEntity> = emptyList()
) {
    val size get() = events.size + tasks.size + reminders.size + context.size
}

/** [skipped]: unusable entries. [recurring]: series of which only the first date was taken. */
data class ParsedBackup(val data: BackupData, val skipped: Int = 0, val recurring: Int = 0)

class BackupException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { TOO_LARGE, UNREADABLE, NEWER_VERSION, TOO_MANY_REMINDERS }
}

/** Reads and writes Dayflow's export files (JSON backup, iCalendar). Pure JVM code; all input is untrusted. */
object DataTransfer {
    // shortcut: fixed caps against hostile files; raise them if a real backup ever exceeds them.
    const val MAX_BYTES = 10 * 1024 * 1024
    const val MAX_ENTRIES = 20_000
    private const val FORMAT = "dayflow-backup"
    private const val VERSION = 1
    private const val UID_SUFFIX = "@dayflow"

    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): ParsedBackup {
        val body = text.removePrefix("\uFEFF").trimStart()
        val parsed = when {
            body.startsWith("{") -> fromJson(body)
            body.startsWith("BEGIN:VCALENDAR", ignoreCase = true) -> fromIcs(body, zone)
            else -> throw BackupException(BackupException.Reason.UNREADABLE)
        }
        if (parsed.data.size > MAX_ENTRIES) throw BackupException(BackupException.Reason.TOO_LARGE)
        return parsed
    }

    /** Only what is not stored yet; existing entries are never overwritten. */
    fun newEntries(existing: BackupData, incoming: BackupData): BackupData {
        fun key(c: ContextEntryEntity) = c.kind to c.term.lowercase()
        val eventIds = existing.events.map { it.id }.toSet()
        val taskIds = existing.tasks.map { it.id }.toSet()
        val reminderIds = existing.reminders.map { it.id }.toSet()
        val contextIds = existing.context.map { it.id }.toSet()
        val terms = existing.context.map(::key).toSet()
        return BackupData(
            events = incoming.events.filter { it.id !in eventIds }.distinctBy { it.id },
            tasks = incoming.tasks.filter { it.id !in taskIds }.distinctBy { it.id },
            reminders = incoming.reminders.filter { it.id !in reminderIds }.distinctBy { it.id },
            context = incoming.context.filter { it.id !in contextIds && key(it) !in terms }
                .distinctBy { it.id }.distinctBy(::key)
        )
    }

    private fun clean(value: String, max: Int = 300): String =
        value.replace(Regex("[\\x00-\\x1F\\x7F]+"), " ").trim().take(max)

    // ------------------------------------------------------------------
    // JSON
    // ------------------------------------------------------------------

    fun toJson(data: BackupData, exportedAt: Long = System.currentTimeMillis()): String {
        fun <T> array(items: List<T>, fields: JSONObject.(T) -> Unit) =
            JSONArray().apply { items.forEach { put(JSONObject().apply { fields(it) }) } }
        return JSONObject()
            .put("format", FORMAT).put("version", VERSION).put("exportedAt", exportedAt)
            // calendarEventId is left out on purpose: it is a row number of this device's calendar.
            .put("events", array(data.events) {
                put("id", it.id); put("time", it.time); put("title", it.title); put("location", it.location)
                put("dateLabel", it.dateLabel); put("sourceType", it.sourceType); put("createdAt", it.createdAt)
                put("startMillis", it.startMillis)
            })
            .put("tasks", array(data.tasks) {
                put("id", it.id); put("title", it.title); put("completed", it.completed); put("dueDate", it.dueDate)
                put("sourceType", it.sourceType); put("createdAt", it.createdAt); put("dueMillis", it.dueMillis)
                put("completedAt", it.completedAt); put("postponedAt", it.postponedAt)
                put("postponeCount", it.postponeCount); put("archived", it.archived)
            })
            .put("reminders", array(data.reminders) {
                put("id", it.id); put("title", it.title); put("timeLabel", it.timeLabel)
                put("scheduledTimeMillis", it.scheduledTimeMillis); put("sourceType", it.sourceType)
                put("dismissed", it.dismissed); put("createdAt", it.createdAt)
                put("completedAt", it.completedAt)
            })
            .put("context", array(data.context) {
                put("id", it.id); put("kind", it.kind); put("term", it.term); put("value", it.value)
                put("weekdays", it.weekdays); put("time", it.time); put("usageCount", it.usageCount)
                put("createdAt", it.createdAt)
            })
            .toString(2)
    }

    private fun fromJson(text: String): ParsedBackup {
        val root = runCatching { JSONObject(text) }.getOrNull()
        if (root == null || root.optString("format") != FORMAT) throw BackupException(BackupException.Reason.UNREADABLE)
        if (root.optInt("version", 0) > VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION)
        var skipped = 0

        fun <T : Any> read(name: String, map: (JSONObject) -> T?): List<T> {
            val array = root.optJSONArray(name) ?: return emptyList()
            if (array.length() > MAX_ENTRIES) throw BackupException(BackupException.Reason.TOO_LARGE)
            return (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let(map).also { if (it == null) skipped++ }
            }
        }
        fun JSONObject.text(key: String, max: Int = 300) = if (isNull(key)) "" else clean(optString(key), max)
        fun JSONObject.id() = text("id", 200).ifEmpty { null }
        fun JSONObject.millis(key: String) = if (isNull(key)) null else optLong(key, -1).takeIf { it >= 0 }
        fun JSONObject.created() = millis("createdAt") ?: System.currentTimeMillis()

        val data = BackupData(
            events = read("events") { o ->
                val id = o.id() ?: return@read null
                val title = o.text("title").ifEmpty { return@read null }
                EventEntity(
                    id, o.text("time"), title, o.text("location").ifEmpty { null }, o.text("dateLabel"),
                    o.text("sourceType"), o.created(), o.millis("startMillis")
                )
            },
            tasks = read("tasks") { o ->
                val id = o.id() ?: return@read null
                val title = o.text("title").ifEmpty { return@read null }
                TaskEntity(
                    id, title, o.optBoolean("completed"), o.text("dueDate").ifEmpty { null },
                    o.text("sourceType"), o.created(), o.millis("dueMillis"), o.millis("completedAt"), o.millis("postponedAt"),
                    o.optInt("postponeCount").coerceAtLeast(0), o.optBoolean("archived")
                )
            },
            reminders = read("reminders") { o ->
                val id = o.id() ?: return@read null
                val title = o.text("title").ifEmpty { return@read null }
                val at = o.millis("scheduledTimeMillis") ?: return@read null
                ReminderEntity(
                    id, title, o.text("timeLabel"), at, o.text("sourceType"), o.optBoolean("dismissed"), o.created(),
                    o.millis("completedAt")
                )
            },
            context = read("context") { o ->
                val id = o.id() ?: return@read null
                val term = o.text("term", 200).ifEmpty { return@read null }
                val kind = o.text("kind").takeIf {
                    it == ContextEntryEntity.KIND_ALIAS || it == ContextEntryEntity.KIND_CONTACT || it == ContextEntryEntity.KIND_ROUTINE
                } ?: return@read null
                ContextEntryEntity(
                    id, kind, term, o.text("value", 200),
                    // The settings screen indexes day names with these, so only 1..7 may get in.
                    o.text("weekdays").split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }
                        .distinct().joinToString(","),
                    o.text("time").takeIf { it.matches(Regex("([01]\\d|2[0-3]):[0-5]\\d")) }.orEmpty(),
                    o.optInt("usageCount").coerceAtLeast(0), o.created()
                )
            }
        )
        return ParsedBackup(data, skipped)
    }

    // ------------------------------------------------------------------
    // iCalendar (RFC 5545)
    // ------------------------------------------------------------------

    private val utcStamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)
    private val localStamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT)

    /** Returns the file and how many events had to be left out because they have no start. */
    fun toIcs(data: BackupData, now: Long = System.currentTimeMillis()): Pair<String, Int> {
        val out = StringBuilder()
        fun line(content: String) = fold(out, content)
        fun stamp(millis: Long) = utcStamp.format(Instant.ofEpochMilli(millis))
        fun escape(v: String) = v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
            .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n")
        fun component(type: String, id: String, title: String, body: () -> Unit) {
            line("BEGIN:$type")
            line("UID:${escape(id)}$UID_SUFFIX")
            line("DTSTAMP:${stamp(now)}")
            line("SUMMARY:${escape(title)}")
            body()
            line("END:$type")
        }

        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//Dayflow//Dayflow Android//EN")
        var withoutStart = 0
        data.events.forEach { e ->
            val start = e.startMillis
            if (start == null) withoutStart++ else component("VEVENT", e.id, e.title) {
                line("DTSTART:${stamp(start)}")
                line("DTEND:${stamp(start + 3_600_000L)}")
                e.location?.let { line("LOCATION:${escape(it)}") }
            }
        }
        data.tasks.filterNot { it.archived }.forEach { t ->
            component("VTODO", t.id, t.title) {
                t.dueMillis?.let { line("DUE:${stamp(it)}") }
                line("STATUS:${if (t.completed) "COMPLETED" else "NEEDS-ACTION"}")
            }
        }
        data.reminders.forEach { r ->
            component("VTODO", r.id, r.title) {
                line("X-DAYFLOW-TYPE:REMINDER")
                line("DUE:${stamp(r.scheduledTimeMillis)}")
                line("STATUS:${if (r.dismissed) "COMPLETED" else "NEEDS-ACTION"}")
                if (!r.dismissed) {
                    line("BEGIN:VALARM")
                    line("ACTION:DISPLAY")
                    line("DESCRIPTION:${escape(r.title)}")
                    line("TRIGGER;VALUE=DATE-TIME:${stamp(r.scheduledTimeMillis)}")
                    line("END:VALARM")
                }
            }
        }
        line("END:VCALENDAR")
        return out.toString() to withoutStart
    }

    /** Lines of at most 75 octets, never splitting a UTF-8 character. */
    private fun fold(out: StringBuilder, content: String) {
        var octets = 0
        var i = 0
        while (i < content.length) {
            val cp = content.codePointAt(i)
            val size = if (cp < 0x80) 1 else if (cp < 0x800) 2 else if (cp < 0x10000) 3 else 4
            if (octets + size > 75) {
                out.append("\r\n ")
                octets = 1
            }
            out.appendCodePoint(cp)
            octets += size
            i += Character.charCount(cp)
        }
        out.append("\r\n")
    }

    private class Property(val params: Map<String, String>, val value: String)
    private class When(val millis: Long, val time: String, val date: LocalDate)

    private fun fromIcs(text: String, zone: ZoneId): ParsedBackup {
        val events = mutableListOf<EventEntity>()
        val tasks = mutableListOf<TaskEntity>()
        val reminders = mutableListOf<ReminderEntity>()
        var skipped = 0
        var recurring = 0
        var type: String? = null
        var nested = 0
        var closed = false
        var props = mutableMapOf<String, Property>()
        val now = System.currentTimeMillis()

        fun finish(kind: String) {
            val title = clean(unescape(props["SUMMARY"]?.value.orEmpty()))
            // Changed or cancelled single dates of a series would otherwise show up as extra entries.
            if (title.isEmpty() || "RECURRENCE-ID" in props || props["STATUS"]?.value.equals("CANCELLED", true)) {
                skipped++
                return
            }
            val start = props[if (kind == "VEVENT") "DTSTART" else "DUE"]?.let { time(it, zone) }
            var uid = clean(unescape(props["UID"]?.value.orEmpty()).removeSuffix(UID_SUFFIX), Int.MAX_VALUE)
                // Without a UID the content decides, so importing the file again adds nothing.
                .ifEmpty { UUID.nameUUIDFromBytes("$kind|$title|${start?.millis}".toByteArray()).toString() }
            // Cutting a long UID would merge different entries; hash all of it instead.
            if (uid.length > 200) uid = UUID.nameUUIDFromBytes(uid.toByteArray()).toString()
            val completed = props["STATUS"]?.value.equals("COMPLETED", true) || "COMPLETED" in props
            val isReminder = props["X-DAYFLOW-TYPE"]?.value.equals("REMINDER", true)
            if (kind == "VEVENT") {
                if (start == null) {
                    skipped++
                    return
                }
                val location = clean(unescape(props["LOCATION"]?.value.orEmpty())).ifEmpty { null }
                events += EventEntity(uid, start.time, title, location, start.date.toString(), "custom", now, start.millis)
            } else if (isReminder && start != null) {
                val label = listOf(start.date.toString(), start.time).filter { it.isNotEmpty() }.joinToString(" · ")
                reminders += ReminderEntity(uid, title, label, start.millis, "custom", completed, now)
            } else {
                tasks += TaskEntity(uid, title, completed, start?.date?.toString(), "custom", now, start?.millis)
            }
            if ("RRULE" in props) recurring++
        }

        // Unfold continuation lines before looking at them.
        for (raw in text.replace(Regex("\r?\n[ \t]"), "").lineSequence()) {
            val colon = valueSeparator(raw)
            if (colon < 0) continue
            val head = raw.substring(0, colon).split(';')
            val name = head[0].uppercase(Locale.ROOT)
            val value = raw.substring(colon + 1).trimEnd('\r')
            val block = value.uppercase(Locale.ROOT)
            when {
                name == "BEGIN" && type != null -> nested++
                name == "BEGIN" && (block == "VEVENT" || block == "VTODO") -> {
                    type = block
                    props = mutableMapOf()
                }
                name == "END" && nested > 0 -> nested--
                name == "END" && block == type -> {
                    finish(block)
                    type = null
                    if (events.size + tasks.size + reminders.size > MAX_ENTRIES) {
                        throw BackupException(BackupException.Reason.TOO_LARGE)
                    }
                }
                name == "END" && block == "VCALENDAR" -> closed = true
                // Properties of VALARM and other sub-components are ignored.
                type != null && nested == 0 -> props[name] = Property(
                    head.drop(1).associate { it.substringBefore('=').uppercase(Locale.ROOT) to it.substringAfter('=').trim('"') },
                    value
                )
            }
        }
        // A cut-off file must not be imported half.
        if (!closed || type != null) throw BackupException(BackupException.Reason.UNREADABLE)
        return ParsedBackup(BackupData(events, tasks, reminders), skipped, recurring)
    }

    /** First ':' outside a quoted parameter value. */
    private fun valueSeparator(line: String): Int {
        var quoted = false
        line.forEachIndexed { i, c ->
            if (c == '"') quoted = !quoted
            if (c == ':' && !quoted) return i
        }
        return -1
    }

    private fun unescape(v: String) = v.replace(Regex("\\\\(.)")) {
        val c = it.groupValues[1]
        if (c == "n" || c == "N") "\n" else c
    }

    private fun time(p: Property, zone: ZoneId): When? = runCatching {
        val v = p.value.trim()
        if (v.length == 8) {
            val date = LocalDate.parse(v, DateTimeFormatter.BASIC_ISO_DATE)
            When(date.atStartOfDay(zone).toInstant().toEpochMilli(), "", date)
        } else {
            val local = LocalDateTime.parse(v.removeSuffix("Z"), localStamp)
            // Unknown TZID (e.g. Windows zone names) falls back to the device zone.
            val source = if (v.endsWith("Z")) ZoneOffset.UTC
            else p.params["TZID"]?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
            val instant = local.atZone(source).toInstant()
            val here = instant.atZone(zone)
            When(instant.toEpochMilli(), "%02d:%02d".format(Locale.ROOT, here.hour, here.minute), here.toLocalDate())
        }
    }.getOrNull()
}
