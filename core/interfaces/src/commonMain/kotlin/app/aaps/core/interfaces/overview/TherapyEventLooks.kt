package app.aaps.core.interfaces.overview

/**
 * How the treatment belt shows a therapy event. Kept on this phone only, beside the database, so the
 * database does not change and an older build simply ignores it. An event is found by its timestamp,
 * which is known before the event is written.
 */
interface TherapyEventLooks {

    /** The event at [timestamp] is not shown on the treatment belt. It is still stored and still goes to Nightscout. */
    suspend fun hideFromBelt(timestamp: Long)

    /** The timestamps of the events that are not shown on the treatment belt. */
    fun hiddenFromBelt(): Set<Long>
}
