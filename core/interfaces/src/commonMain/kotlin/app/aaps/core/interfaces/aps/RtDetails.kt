package app.aaps.core.interfaces.aps

import kotlinx.serialization.Serializable

/**
 * Values that one loop run computed anyway, kept only to show them in the detail dialogs of the
 * overview chips. Nothing reads them back for dosing, and setting them changes no result.
 *
 * They travel with [RT] in the device status, so a client shows the master's numbers. Every value is
 * null when the run did not reach the place where it is computed, or when it is not finite: a NaN or
 * an infinity would break the JSON of the device status (see `DetermineBasalResult.json`).
 *
 * Units: BG in mg/dL, insulin in U, rates in U/h, carbs in g.
 */
@Serializable
data class RtDetails(
    // Dynamic ISF inputs, from `OpenAPSSMBPlugin.calculateRawDynIsf`
    var tdd1D: Double? = null,
    var tdd7D: Double? = null,
    var tddLast24H: Double? = null,
    var tddLast4H: Double? = null,
    var tddLast8to4H: Double? = null,
    /** The TDD of the ISF formula: weighted, times the adjustment factor and the profile percentage. */
    var tddWeighted: Double? = null,
    /** The dynamic ISF adjustment factor in percent, e.g. 100. */
    var adjustmentFactor: Int? = null,
    /** The profile percentage as a multiplier, e.g. 1.0 for 100%. */
    var profileMultiplier: Double? = null,
    var insulinDivisor: Int? = null,
    /** The BG the variable ISF was computed with. */
    var dynIsfBg: Double? = null,
    /** Carbs of the last 24 h and the 7 day average, and whether all 7 days had carbs (the carbs ratio). */
    var carbsLast24H: Double? = null,
    var carbs7D: Double? = null,
    var carbs7DAllDaysHaveCarbs: Boolean? = null,
    /** Whether "adjust sensitivity" of dynamic ISF was on, so the TDD ratio was used. */
    var adjustSensitivity: Boolean? = null,

    // determine_basal (DetermineBasalSMB)
    /** The target before autosens changed it: the middle of min_bg and max_bg (profile or temp target). */
    var profileTargetBG: Double? = null,
    /** True when sensitivity_raises_target or resistance_lowers_target changed the target. */
    var targetAdjusted: Boolean? = null,
    /** The target after that change. */
    var adjustedTargetBG: Double? = null,
    /** Profile basal times the sensitivity ratio, after round_basal. */
    var algorithmBasal: Double? = null,
    var minPredBG: Double? = null,
    var minGuardBG: Double? = null,
    var minIOBPredBG: Double? = null,
    var naiveEventualBG: Double? = null,
    /** The ISF of this run: the variable ISF, or the profile ISF ÷ the sensitivity ratio. */
    var sens: Double? = null,
    /** The low BG threshold the guard is compared with. */
    var threshold: Double? = null,
    /** The sens insulinReq was divided by (future_sens with dynamic ISF). */
    var insulinReqSens: Double? = null,
    /** insulinReq before the max IOB limit. */
    var insulinReqUncapped: Double? = null,
    /** True when max IOB made insulinReq smaller. */
    var maxIobLimited: Boolean? = null,
    var maxSafeBasal: Double? = null,
    /** basal + 2 × insulinReq after round_basal, before the max basal limit. */
    var requestedRate: Double? = null,
    var tempBasalPath: TempBasalPath? = null
)

/** Which part of determine_basal set the temp basal. Null in [RtDetails] for every other part. */
@Serializable
enum class TempBasalPath {

    /** The high temp: `basal + 2 × insulinReq`, then the max basal limit. */
    HIGH_TEMP,

    /** The low temp that holds basal back after an SMB (worstCaseInsulinReq / durationReq). */
    SMB_LOW_TEMP
}

/** The value, or null when it is not finite. */
fun Double.finiteOrNull(): Double? = takeIf { it.isFinite() }
