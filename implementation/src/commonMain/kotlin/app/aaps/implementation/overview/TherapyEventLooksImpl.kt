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

/**
 * How long a look is kept: the belt shows the last days, and Nightscout keeps its own copy. Not longer,
 * because a rule that fires every few minutes would make the setting large.
 */
private val LOOK_KEEP_MS = T.days(30).msecs()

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

    /** The last JSON read and its looks: the overview and the upload ask often, and it changes rarely. */
    private var cache: Pair<String, Map<Long, TherapyEventLook>>? = null

    override suspend fun put(timestamp: Long, look: TherapyEventLook) = writeLock.withLock {
        preferences.put(StringNonKey.TherapyEventLooks, withLook(preferences.get(StringNonKey.TherapyEventLooks), timestamp, look, dateUtil.now()))
    }

    override fun all(): Map<Long, TherapyEventLook> {
        val json = preferences.get(StringNonKey.TherapyEventLooks)
        cache?.let { (cachedJson, looks) -> if (cachedJson == json) return looks }
        return looksIn(json).also { cache = json to it }
    }
}

/** The looks in [json], or none when it cannot be read: a broken look must never stop the belt. */
private fun looksOf(json: String): JsonObject = runCatching { Json.parseToJsonElement(json) as JsonObject }.getOrDefault(JsonObject(emptyMap()))

/** [json] with [look] for the event at [timestamp], and without looks older than [LOOK_KEEP_MS] before [now]. */
internal fun withLook(json: String, timestamp: Long, look: TherapyEventLook, now: Long): String {
    val kept = looksOf(json).filterKeys { (it.toLongOrNull() ?: 0L) >= now - LOOK_KEEP_MS }
    // Who gave the look only matters for a look that goes to Nightscout; hidden alone stays small
    val visual = look.isVisual
    val entry = buildJsonObject {
        if (look.hidden) put("hidden", true)
        look.color?.let { put("color", it) }
        if (look.opacity != 100) put("opacity", look.opacity)
        look.icon?.let { put("icon", it) }
        if (visual) look.source?.let { put("source", it) }
        if (visual) look.id?.let { put("id", it) }
        if (visual) look.name?.let { put("name", it) }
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
