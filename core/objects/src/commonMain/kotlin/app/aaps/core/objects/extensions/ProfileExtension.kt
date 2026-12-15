package app.aaps.core.objects.extensions

import app.aaps.core.data.model.RM
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.nsclient.ProcessedDeviceStatusData
import app.aaps.core.interfaces.profile.Profile
import kotlin.math.abs

/**
 * The BG target the APS is currently running (in mg/dL) when it differs from the plain profile target,
 * i.e. the loop (or, on a client, the master) has overridden it — otherwise `null`.
 *
 * The profile side uses [Profile.getRoundedTargetMgdl] so it's compared the same way the APS rounds
 * min_bg/max_bg to 0.1 mg/dL; without that a non-integer mmol→mg/dL conversion would make every loop
 * run look "adjusted".
 *
 * Null as well when the loop result is not in use, see [usableLastRun]: a disabled loop doses nothing
 * with its old target. A client knows the master's running mode too, so it checks the same.
 *
 * @param now the current time in milliseconds
 */
suspend fun Profile.apsAdjustedTargetMgdl(loop: Loop, config: Config, deviceStatus: ProcessedDeviceStatusData, now: Long): Double? {
    val targetUsed = when {
        config.APS        -> loop.usableLastRun(now)?.constraintsProcessed?.targetBG ?: 0.0
        config.AAPSCLIENT ->
            if (loop.runningMode() == RM.Mode.DISABLED_LOOP) 0.0
            else deviceStatus.getAPSResult()?.targetBG ?: 0.0
        else              -> 0.0
    }
    return if (targetUsed != 0.0 && abs(getRoundedTargetMgdl() - targetUsed) > 0.01) targetUsed else null
}
