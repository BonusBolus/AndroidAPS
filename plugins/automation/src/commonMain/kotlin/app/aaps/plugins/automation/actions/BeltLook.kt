package app.aaps.plugins.automation.actions

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.overview.TherapyEventLook
import app.aaps.core.interfaces.overview.TherapyEventLooks
import app.aaps.core.ui.compose.LOOK_OPACITY_RANGE
import app.aaps.core.ui.compose.lookColorOf
import app.aaps.core.utils.lenientBoolean
import app.aaps.core.utils.lenientInt
import app.aaps.core.utils.lenientStringOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

/**
 * How the treatment belt shows the therapy event an automation action writes: shown or not, and its
 * colour, opacity and icon. Shared by [ActionCarePortalEvent] and [ActionNotification]. A rule saved
 * before these options reads as "shown, as the event type".
 */
class BeltLook {

    /** False: the event is not drawn on the treatment belt. It is still stored and still goes to Nightscout. */
    var showOnBelt = true

    /** `#RRGGBB`. Null: the colour of the event type. */
    var color: String? = null

    /** Percent, for the bar of an event with a duration. */
    var opacity = 100

    /** The key of a scene icon. Null: the icon of the event type. */
    var icon: String? = null

    fun putInto(json: JsonObjectBuilder) {
        json.put("showOnBelt", showOnBelt)
        json.put("lookColor", color)
        json.put("lookOpacity", opacity)
        json.put("lookIcon", icon)
    }

    fun readFrom(o: JsonObject) {
        showOnBelt = o.lenientBoolean("showOnBelt", true)
        color = o.lenientStringOrNull("lookColor")?.takeIf { lookColorOf(it) != null }
        opacity = o.lenientInt("lookOpacity", 100).coerceIn(LOOK_OPACITY_RANGE)
        icon = o.lenientStringOrNull("lookIcon")?.takeIf { it.isNotBlank() }
    }

    /**
     * Stores the look of the event at [timestamp], when there is one to store. Call it BEFORE the event
     * is written, so the belt never draws the event without it. A failure is only logged: the event
     * must still be written.
     *
     * @param visual false where the event type has no look of its own (only hiding counts)
     */
    suspend fun store(looks: TherapyEventLooks, timestamp: Long, ruleId: String?, ruleName: String?, visual: Boolean, aapsLogger: AAPSLogger) {
        val look = TherapyEventLook(
            hidden = !showOnBelt,
            color = color.takeIf { visual },
            opacity = if (visual) opacity else 100,
            icon = icon.takeIf { visual },
            source = TherapyEventLook.SOURCE_AUTOMATION,
            id = ruleId,
            name = ruleName?.takeIf { it.isNotEmpty() }
        )
        if (!look.hidden && !look.isVisual) return
        try {
            looks.put(timestamp, look)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            aapsLogger.error(LTag.AUTOMATION, "Could not store the look of the event in the treatment belt", e)
        }
    }
}
