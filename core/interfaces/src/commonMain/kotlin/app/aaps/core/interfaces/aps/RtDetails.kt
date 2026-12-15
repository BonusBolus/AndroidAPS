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
    /** The ISF the naive eventual BG was computed with: [sens], or min(sens, profile sens) without dynamic ISF and IOB ≤ 0. */
    var naiveSens: Double? = null,
    /** dev of eventual BG = naive + dev, in mg/dL: 6 × ([deviationDelta] − [bgi]). */
    var deviation: Double? = null,
    /** The BG change from insulin alone in mg/dL per 5 min: −activity × sens × 5. */
    var bgi: Double? = null,
    /** The insulin activity of the run in U per minute, as [bgi] used it. */
    var activity: Double? = null,
    /** The delta dev was made from in mg/dL per 5 min: min delta, else min avg delta (the lower of the short and long average), else the long average delta. */
    var deviationDelta: Double? = null,
    /** Which delta [deviationDelta] is: 0 = min delta, 1 = min avg delta, 2 = long average delta. */
    var deviationDeltaFrom: Int? = null,
    /** The glucose status deltas in mg/dL per 5 min: last (2.5-7.5 min ago), short average (2.5-17.5), long average (17.5-42.5). */
    var delta: Double? = null,
    var shortAvgDelta: Double? = null,
    var longAvgDelta: Double? = null,
    /** The ISF of this run: the variable ISF, or the profile ISF ÷ the sensitivity ratio. */
    var sens: Double? = null,
    /** The low BG threshold the guard is compared with. */
    var threshold: Double? = null,
    /** min_bg the threshold was made from: min_bg − 0.5 × (min_bg − 40), after the autosens change of the target. */
    var thresholdMinBg: Double? = null,
    /** The LGS threshold setting when one is set; it is used when it is higher than the value from min_bg. */
    var lgsThreshold: Double? = null,
    /** The sens insulinReq was divided by (future_sens with dynamic ISF). */
    var insulinReqSens: Double? = null,
    /** insulinReq before the max IOB limit. */
    var insulinReqUncapped: Double? = null,
    /** True when max IOB made insulinReq smaller. */
    var maxIobLimited: Boolean? = null,
    var maxSafeBasal: Double? = null,
    /** basal + 2 × insulinReq after round_basal, before the max basal limit. */
    var requestedRate: Double? = null,
    var tempBasalPath: TempBasalPath? = null,

    // What the temp basal checks before the high temp: min(delta, short avg delta), the expected delta and max_bg
    // (after the autosens change of the target), in mg/dL. With them a dialog can show the rate without SMB.
    var minDelta: Double? = null,
    var expectedDelta: Double? = null,
    var maxBg: Double? = null,
    /** True when eventual BG < min BG, but BG rises faster than expected: the profile basal is set. */
    var basalRising: Boolean? = null,
    /** True when that rise is there, but naive eventual BG is below 40 mg/dL: a 30 min zero temp is set. */
    var naiveBelow40: Boolean? = null,
    /** True when SMB is off and min delta < expected delta: the profile basal is set. */
    var basalDeltaBelowExpected: Boolean? = null,
    /** True when SMB is off and min(eventual BG, minPredBG) < max BG: the profile basal is set. */
    var basalInRange: Boolean? = null,
    /** True when IOB > max IOB: the profile basal is set. */
    var basalIobAboveMax: Boolean? = null,

    // The parts of minPredBG. Their lowest values count only from [predLowFromMinutes] (IOB, COB) and
    // [uamLowFromMinutes] (UAM) on. Null when that prediction was not made (its lowest value stayed 999).
    var minCOBPredBG: Double? = null,
    var minUAMPredBG: Double? = null,
    /** minUAMPredBG pulled toward minZTGuardBG when the zero temp line is low. */
    var minZTUAMPredBG: Double? = null,
    /** carbs left × minCOBPredBG + rest × minZTUAMPredBG. Null when that branch was not used. */
    var blendedMinPredBG: Double? = null,
    /** True when carbs were entered in the absorption time (meal_data.carbs is not 0). */
    var carbsEntered: Boolean? = null,
    /** COB ÷ carbs, 0..1. */
    var carbsFraction: Double? = null,
    /** minPredBG before it is held to avgPredBG. */
    var minPredBGMix: Double? = null,
    /** The average of the eventual values that minPredBG may not be above. */
    var avgPredBG: Double? = null,
    /**
     * The last COB value that was above the highest IOB value up to that time (not the highest COB value).
     * Set only when it made minPredBG lower.
     */
    var maxCOBPredBG: Double? = null,
    /** From this many minutes on the lowest IOB and COB values count for minPredBG. */
    var predLowFromMinutes: Int? = null,
    /** From this many minutes on the lowest UAM value counts for minPredBG. */
    var uamLowFromMinutes: Int? = null,

    // The parts of minGuardBG. Null when that prediction was not made (its lowest value stayed 999).
    /** Lowest BG of the COB, UAM, IOB and ZT predictions, without the wait of minPredBG. */
    var minCOBGuardBG: Double? = null,
    var minUAMGuardBG: Double? = null,
    var minIOBGuardBG: Double? = null,
    var minZTGuardBG: Double? = null,
    /** Which lowest values minGuardBG is made of: COB and UAM (blended), COB, UAM, or neither (IOB). */
    var guardUsesCob: Boolean? = null,
    var guardUsesUam: Boolean? = null,
    /** COB ÷ carbs, the share of the COB part when COB and UAM are blended, 0..1. */
    var guardCarbsFraction: Double? = null,

    // The temp basal paths that lower the basal. Booleans, not more TempBasalPath values, so an older
    // client that does not know them still reads the device status.
    /** True when BG or minGuardBG below the low threshold set a zero temp (low glucose suspend). */
    var lowGuardZeroTemp: Boolean? = null,
    /**
     * True when BG was below the low threshold, but IOB was below −basal × 20 ÷ 60 and min delta above 0 and above
     * the expected delta, so the run did not set the zero temp of low glucose suspend and went on.
     */
    var lowGuardSkipped: Boolean? = null,
    /** True when skip neutral temps cancelled the temp because it was 55 min or more past the hour. */
    var cancelBeforeHour: Boolean? = null,
    /** (target − minGuardBG) ÷ sens of that zero temp, or (target − naive eventual BG) ÷ sens of the low temp, in U. */
    var worstCaseInsulinReq: Double? = null,
    /** The minutes of the zero temp of those two paths. */
    var zeroTempMinutes: Int? = null,
    /** True when eventual BG below min BG set a low temp: rate = basal + 2 × insulinReq ([requestedRate]). */
    var lowTempSet: Boolean? = null,
    /** insulinReq of that low temp in U: 2 × min(0, (eventual BG − target) ÷ sens), times [lowTempDeltaFactor]. */
    var lowTempInsulinReq: Double? = null,
    /** The sens of that low temp (future_sens with dynamic ISF). */
    var lowTempSens: Double? = null,
    /** minDelta ÷ expectedDelta when BG falls only a little and insulinReq was made smaller by it. Null otherwise. */
    var lowTempDeltaFactor: Double? = null,

    // SMB (DetermineBasalSMB)
    /** max_iob of this run in U. */
    var maxIob: Double? = null,
    /** The result of enable_smb: SMB allowed by the settings and conditions, before the guards below. */
    var smbEnabled: Boolean? = null,
    /** True when minGuardBG < threshold switched SMB off. */
    var smbBlockedByGuard: Boolean? = null,
    /** True when maxDelta > 20 % of BG switched SMB off. */
    var smbBlockedByMaxDelta: Boolean? = null,
    /** The SMB limit in U: round(current basal × minutes ÷ 60, 1). Null when the SMB part did not run. */
    var maxBolus: Double? = null,
    /** The minutes of basal of that limit, and whether the UAM minutes were used (IOB > COB ÷ IC). */
    var smbMinutes: Int? = null,
    var smbUamMinutes: Boolean? = null,
    /** min(insulinReq ÷ 2, maxBolus), before rounding down to the pump step. */
    var microBolusUnrounded: Double? = null,
    var bolusIncrement: Double? = null,
    /** The micro bolus after rounding down to the pump step (asked for when the interval has passed). */
    var microBolus: Double? = null,
    /** The SMB interval in minutes, and whether the last bolus was too recent. */
    var smbIntervalMinutes: Int? = null,
    var smbTooSoon: Boolean? = null,
    /** Time of the last bolus the SMB interval counts from, in ms. Null when there was none (time 0). */
    var lastBolusTime: Long? = null,
    /** The microBolusAllowed input of determine_basal: false when SMB was not allowed before enable_smb. */
    var microBolusAllowed: Boolean? = null,
    // Which enable_smb rule decided. Only the one that returned is true, the others stay null.
    /** SMB on because "enable SMB always" is set. */
    var smbOnAlways: Boolean? = null,
    /** SMB on because there is COB. */
    var smbOnCob: Boolean? = null,
    /** SMB on because carbs were entered in the last 6 h. */
    var smbOnAfterCarbs: Boolean? = null,
    /** SMB on because a low temp target (below 100 mg/dL) is set. */
    var smbOnLowTt: Boolean? = null,
    /** SMB off because a high temp target is set and SMB with a high temp target is not allowed. */
    var smbOffHighTt: Boolean? = null,
    /** The max delta of the "maxDelta > 20 % of BG" check: max(delta, short avg delta, long avg delta), in mg/dL per 5 min. */
    var maxDelta: Double? = null,
    /** The insulin the SMB low temp holds back, in U: (target − (naive eventual BG + minIOBPredBG) ÷ 2) ÷ sens. */
    var smbHoldBackInsulin: Double? = null,
    /** The minutes of basal that insulin is, before the "too small for an SMB" rule and the rounding to 30 min. */
    var smbHoldBackMinutes: Int? = null,
    /** The rate of the 30 min SMB low temp in U/h, set only when less than 30 minutes are held back. */
    var smbLowTempRate: Double? = null,
    /** Which rule left the running temp basal (or no temp) as it was. Null when the run set or cancelled a temp. */
    var keepRule: KeepRule? = null,
    /** The rate the run asked for when it kept the running temp, in U/h. */
    var keepAskedRate: Double? = null,
    /** The minutes the run asked for when it kept the running temp. */
    var keepAskedMinutes: Int? = null,
    /** The running temp the run kept: its rate in U/h and its minutes left, as the run saw them. */
    var keepTempRate: Double? = null,
    var keepTempMinutes: Int? = null,

    // The predictions before the clamp to 39..401 mg/dL and before the flat end is cut off, rounded to
    // whole mg/dL. Set only when that changed the curve, so the device status stays small. Null when a
    // value was not finite, or when that curve was not stored.
    var predIobRaw: List<Double>? = null,
    var predZtRaw: List<Double>? = null,
    var predCobRaw: List<Double>? = null,
    var predUamRaw: List<Double>? = null
)

/** Which part of determine_basal set the temp basal. Null in [RtDetails] for every other part. */
@Serializable
enum class TempBasalPath {

    /** The high temp: `basal + 2 × insulinReq`, then the max basal limit. */
    HIGH_TEMP,

    /** The low temp that holds basal back after an SMB (worstCaseInsulinReq / durationReq). */
    SMB_LOW_TEMP
}

/**
 * Why determine_basal left the running temp basal as it was.
 *
 * Do not add or rename values: an unknown enum value fails decoding of the stored and uploaded RT on an older
 * build (ignoreUnknownKeys does not cover enum values). Add a new field instead.
 */
@Serializable
enum class KeepRule {

    /** `setTempBasal`: more than (asked minutes − 10) left, at most 120, and the asked rate within ±20 % of the temp. */
    CLOSE_TO_ASKED,

    /** `setTempBasal`: the asked rate is the profile basal, skip neutral temps is on and no temp runs. */
    NEUTRAL_NO_TEMP,

    /** The basal was asked: a temp with more than 15 minutes left runs at that basal (pump steps). */
    SAME_AS_BASAL,

    /** Low temp: a temp with more than 5 minutes left runs, and the asked rate is at least 80 % of it. */
    LOW_CLOSE,

    /** High temp: a temp with more than 5 minutes left runs at or above the asked rate (pump steps). */
    HIGH_ENOUGH,

    /** The run was aborted on a value that is not finite, and the temp was at or below the basal. */
    ABORTED
}

/** The value, or null when it is not finite. */
fun Double.finiteOrNull(): Double? = takeIf { it.isFinite() }
