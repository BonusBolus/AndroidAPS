package app.aaps.core.objects.extensions

import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.model.RM
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.aps.Loop

/**
 * The last loop run, or null when its result is not in use now. Display only.
 *
 * - In `DISABLED_LOOP` the loop does not run at all, so [Loop.lastRun] keeps the result from before the
 *   loop was disabled. That result is not used any more.
 * - A run older than [Constants.OLD_BG_MINUTES] is not used either, the same limit as for accepting an
 *   open loop suggestion. This also covers a loop that stopped running, for example without CGM data.
 *
 * The paused modes (suspended, disconnected pump, super bolus) still run the algorithm, so their result
 * is fresh and is kept: it is what the loop uses again when it resumes.
 *
 * @param now the current time in milliseconds
 */
suspend fun Loop.usableLastRun(now: Long): Loop.LastRun? {
    if (runningMode() == RM.Mode.DISABLED_LOOP) return null
    return lastRun?.takeIf { it.lastAPSRun >= now - T.mins(Constants.OLD_BG_MINUTES).msecs() }
}
