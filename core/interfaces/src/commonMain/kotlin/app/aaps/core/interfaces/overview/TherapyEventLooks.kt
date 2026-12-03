package app.aaps.core.interfaces.overview

/**
 * How the treatment belt shows one therapy event, chosen by the scene or the automation rule that
 * wrote it. Every field is optional: what is not set comes from the event type, as for any other event.
 */
data class TherapyEventLook(
    /** Not drawn on the treatment belt. The event is still stored and still goes to Nightscout. */
    val hidden: Boolean = false,
    /** The colour as `#RRGGBB`. Null: the colour of the event type. */
    val color: String? = null,
    /** How strong the bar of an event with a duration is, in percent (10..100). The icon is always full colour. */
    val opacity: Int = 100,
    /** The key of a scene icon, see `SceneIcons`. Null: the icon of the event type. */
    val icon: String? = null,
    /** Who gave the look: [SOURCE_SCENE] or [SOURCE_AUTOMATION]. */
    val source: String? = null,
    /** The id of that scene or rule, so a viewer can group the events. */
    val id: String? = null,
    /** Its name at the time of the event, so the history stays right after a rename. */
    val name: String? = null
) {

    /** Whether this look changes how the event is drawn, beyond hiding it. Only such a look goes to Nightscout. */
    val isVisual: Boolean get() = color != null || icon != null || opacity != 100

    companion object {

        const val SOURCE_SCENE = "scene"
        const val SOURCE_AUTOMATION = "automation"
    }
}

/**
 * The looks of therapy events. Kept on this phone only, beside the database, so the database does not
 * change and an older build simply ignores them. An event is found by its timestamp, which is known
 * before the event is written: write the look first, then the event, so the belt and the Nightscout
 * upload never see the event without it.
 */
interface TherapyEventLooks {

    /** Sets the look of the event at [timestamp], replacing an older one. */
    suspend fun put(timestamp: Long, look: TherapyEventLook)

    /** All looks, by event timestamp. */
    fun all(): Map<Long, TherapyEventLook>
}
