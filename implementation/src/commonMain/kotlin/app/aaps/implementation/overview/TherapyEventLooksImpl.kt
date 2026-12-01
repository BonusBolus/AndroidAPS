package app.aaps.implementation.overview

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.overview.TherapyEventLooks
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.StringNonKey
import app.aaps.core.keys.interfaces.Preferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

    override suspend fun hideFromBelt(timestamp: Long) = writeLock.withLock {
        preferences.put(StringNonKey.TherapyEventLooks, withHidden(preferences.get(StringNonKey.TherapyEventLooks), timestamp, dateUtil.now()))
    }

    override fun hiddenFromBelt(): Set<Long> = hiddenIn(preferences.get(StringNonKey.TherapyEventLooks))
}

/** The looks in [json], or none when it cannot be read: a broken look must never stop the belt. */
private fun looksOf(json: String): JsonObject = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrDefault(JsonObject(emptyMap()))

/** [json] with the event at [timestamp] hidden, and without looks older than [LOOK_KEEP_MS] before [now]. */
internal fun withHidden(json: String, timestamp: Long, now: Long): String {
    val kept = looksOf(json).filterKeys { (it.toLongOrNull() ?: 0L) >= now - LOOK_KEEP_MS }
    return JsonObject(kept + (timestamp.toString() to buildJsonObject { put("hidden", true) })).toString()
}

/** The timestamps of the hidden events in [json]. */
internal fun hiddenIn(json: String): Set<Long> =
    looksOf(json).entries
        .filter { (_, look) -> runCatching { look.jsonObject["hidden"]?.jsonPrimitive?.booleanOrNull }.getOrNull() == true }
        .mapNotNull { it.key.toLongOrNull() }
        .toSet()
