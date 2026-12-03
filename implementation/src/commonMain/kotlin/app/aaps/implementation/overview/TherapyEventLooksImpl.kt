package app.aaps.implementation.overview

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.overview.TherapyEventLook
import app.aaps.core.interfaces.overview.TherapyEventLooks
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.StringNonKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.utils.lenientBoolean
import app.aaps.core.utils.lenientInt
import app.aaps.core.utils.lenientStringOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How long a look is kept: the belt shows only the last days, and Nightscout keeps its own copy. */
private val LOOK_KEEP_MS = T.days(90).msecs()

/**
 * The looks as JSON in [StringNonKey.TherapyEventLooks]: an object from the event timestamp to its
 * look, for example `{"1764590400000":{"hidden":true}}`.
 */
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
class TherapyEventLooksImpl(
    private val preferences: Preferences,
    private val dateUtil: DateUtil
) : TherapyEventLooks {

    private val writeLock = Mutex()

    override suspend fun put(timestamp: Long, look: TherapyEventLook) = writeLock.withLock {
        preferences.put(StringNonKey.TherapyEventLooks, withLook(preferences.get(StringNonKey.TherapyEventLooks), timestamp, look, dateUtil.now()))
    }

    override fun all(): Map<Long, TherapyEventLook> = looksIn(preferences.get(StringNonKey.TherapyEventLooks))
}

/** The looks in [json], or none when it cannot be read: a broken look must never stop the belt. */
private fun looksOf(json: String): JsonObject = runCatching { Json.parseToJsonElement(json) as JsonObject }.getOrDefault(JsonObject(emptyMap()))

/** [json] with [look] for the event at [timestamp], and without looks older than [LOOK_KEEP_MS] before [now]. */
internal fun withLook(json: String, timestamp: Long, look: TherapyEventLook, now: Long): String {
    val kept = looksOf(json).filterKeys { (it.toLongOrNull() ?: 0L) >= now - LOOK_KEEP_MS }
    val entry = buildJsonObject {
        if (look.hidden) put("hidden", true)
        look.color?.let { put("color", it) }
        if (look.opacity != 100) put("opacity", look.opacity)
        look.icon?.let { put("icon", it) }
        look.source?.let { put("source", it) }
        look.id?.let { put("id", it) }
        look.name?.let { put("name", it) }
    }
    return JsonObject(kept + (timestamp.toString() to entry)).toString()
}

/** The looks in [json], by event timestamp. An entry that cannot be read is left out, never half read. */
internal fun looksIn(json: String): Map<Long, TherapyEventLook> =
    looksOf(json).entries.mapNotNull { (key, value) ->
        val timestamp = key.toLongOrNull() ?: return@mapNotNull null
        val o = value as? JsonObject ?: return@mapNotNull null
        timestamp to TherapyEventLook(
            hidden = o.lenientBoolean("hidden", false),
            color = o.lenientStringOrNull("color")?.takeIf { COLOR_PATTERN.matches(it) },
            opacity = o.lenientInt("opacity", 100).coerceIn(10, 100),
            icon = o.lenientStringOrNull("icon"),
            source = o.lenientStringOrNull("source"),
            id = o.lenientStringOrNull("id"),
            name = o.lenientStringOrNull("name")
        )
    }.toMap()

/** `#RRGGBB`, the only colour form a look stores. */
private val COLOR_PATTERN = Regex("#[0-9A-Fa-f]{6}")
