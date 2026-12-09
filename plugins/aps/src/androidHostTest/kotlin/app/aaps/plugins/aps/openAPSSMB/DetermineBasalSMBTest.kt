package app.aaps.plugins.aps.openAPSSMB

import app.aaps.core.data.configuration.Constants
import app.aaps.core.interfaces.aps.APSResult
import app.aaps.core.interfaces.aps.AutosensResult
import app.aaps.core.interfaces.aps.CurrentTemp
import app.aaps.core.interfaces.aps.GlucoseStatusSMB
import app.aaps.core.interfaces.aps.IobTotal
import app.aaps.core.interfaces.aps.KeepRule
import app.aaps.core.interfaces.aps.MealData
import app.aaps.core.interfaces.aps.OapsProfile
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.shared.tests.TestBaseWithProfile
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Guards against non-finite values escaping the algorithm.
 *
 * These are the first tests that run `determine_basal` itself - the plugin tests mock this class out,
 * and every replay fixture in `app/src/androidTest/assets/results/` has both carbs and mealCOB at 0,
 * so the whole COB prediction path had no coverage at all.
 */
class DetermineBasalSMBTest : TestBaseWithProfile() {

    private lateinit var sut: DetermineBasalSMB

    private val currentTime = 1656358822000L

    @BeforeEach
    fun setup() {
        sut = DetermineBasalSMB(profileUtil, fabricPrivacy)
    }

    // BG well above target and steady, timestamped now so the bad-CGM guard does not return early.
    private fun glucoseStatus() = GlucoseStatusSMB(
        glucose = 150.0,
        noise = 0.0,
        delta = 5.0,
        shortAvgDelta = 5.0,
        longAvgDelta = 5.0,
        date = currentTime
    )

    // 48 ticks is what IobCobCalculatorPlugin.calculateIobArrayForSMB produces. The COB prediction
    // only lowers minCOBPredBG after 18 ticks and UAM after 12, so a shorter array would silently
    // skip the blend this test is about. Every tick needs iobWithZeroTemp or determine_basal throws.
    private fun iobArray() = Array(48) { i ->
        val time = currentTime + i * 5 * 60000L
        IobTotal(
            time = time,
            iob = 1.0,
            activity = 0.0,
            lastBolusTime = currentTime - 3600000L,
            iobWithZeroTemp = IobTotal(time = time, iob = 1.0, activity = 0.0)
        )
    }

    private fun profile() = OapsProfile(
        dia = 0.0,
        min_5m_carbimpact = 0.0,
        max_iob = 7.0,
        max_daily_basal = 1.0,
        max_basal = 4.0,
        min_bg = 100.0,
        max_bg = 100.0,
        target_bg = 100.0,
        carb_ratio = 10.0,
        sens = 50.0,
        autosens_adjust_targets = false,
        max_daily_safety_multiplier = 3.0,
        current_basal_safety_multiplier = 4.0,
        high_temptarget_raises_sensitivity = false,
        low_temptarget_lowers_sensitivity = false,
        sensitivity_raises_target = false,
        resistance_lowers_target = false,
        adv_target_adjustments = false,
        exercise_mode = false,
        half_basal_exercise_target = 160,
        maxCOB = 120,
        skip_neutral_temps = false,
        remainingCarbsCap = 90,
        enableUAM = true,
        A52_risk_enable = false,
        SMBInterval = 3,
        enableSMB_with_COB = false,
        enableSMB_with_temptarget = false,
        allowSMB_with_high_temptarget = false,
        enableSMB_always = false,
        enableSMB_after_carbs = false,
        maxSMBBasalMinutes = 30,
        maxUAMSMBBasalMinutes = 30,
        bolus_increment = 0.1,
        carbsReqThreshold = 1,
        current_basal = 1.0,
        temptargetSet = false,
        autosens_max = 1.2,
        out_units = "mg/dl",
        lgsThreshold = null,
        variable_sens = 50.0,
        insulinDivisor = 75,
        TDD = 40.0
    )

    private fun run(mealData: MealData, currentTemp: CurrentTemp = CurrentTemp(0, 0.0, null), flatBGsDetected: Boolean = false): RT =
        sut.determine_basal(
            glucose_status = glucoseStatus(),
            currenttemp = currentTemp,
            iob_data_array = iobArray(),
            profile = profile(),
            autosens_data = AutosensResult(ratio = 1.0),
            meal_data = mealData,
            microBolusAllowed = false,
            currentTime = currentTime,
            flatBGsDetected = flatBGsDetected,
            dynIsfMode = false
        )

    private fun runAt(bg: Double, delta: Double, profile: OapsProfile = profile(), iob: Array<IobTotal> = iobArray()): RT =
        sut.determine_basal(
            glucose_status = GlucoseStatusSMB(glucose = bg, noise = 0.0, delta = delta, shortAvgDelta = delta, longAvgDelta = delta, date = currentTime),
            currenttemp = CurrentTemp(0, 0.0, null),
            iob_data_array = iob,
            profile = profile,
            autosens_data = AutosensResult(ratio = 1.0),
            meal_data = MealData(
                carbs = 0.0,
                mealCOB = 0.0,
                slopeFromMaxDeviation = 0.0,
                slopeFromMinDeviation = 0.0,
                lastBolusTime = currentTime - 3600000L,
                lastCarbTime = currentTime - 4 * 3600000L
            ),
            microBolusAllowed = false,
            currentTime = currentTime,
            flatBGsDetected = false,
            dynIsfMode = false
        )

    /** Dividing by the basal gave Infinity, and every such loop run was reported as a non-finite value. */
    @Test
    fun `a basal of 0 is not reported as a non-finite value and still gives a zero temp`() {
        listOf(100.0 to 0.0, 100.0 to -5.0, 60.0 to -5.0).forEach { (bg, delta) ->
            val rT = runAt(bg, delta, profile().copy(current_basal = 0.0))

            assertThat(rT.toString()).doesNotContain("roundNonFinite")
            assertThat(rT.rate).isEqualTo(0.0)
            assertThat(rT.duration).isEqualTo(30)
        }
    }

    /** `round()` is called from many places. A report must say which value broke, or it cannot find the bug. */
    @Test
    fun `a non-finite value is reported with the name of the value`() {
        val badActivity = iobArray().also { ticks -> ticks.forEach { it.activity = Double.NaN } }

        assertThat(runAt(150.0, 5.0, iob = badActivity).toString()).contains("roundNonFinite_deviation=NaN")
    }

    /** SMB logs the two min*PredBG lines to consoleLog, AutoISF to consoleError - join both. */
    private fun RT.console(): String = (consoleLog.orEmpty() + consoleError.orEmpty()).joinToString(" ")

    /**
     * `DetermineBasalResult.stoppedEarly` takes a result without eventual BG for the return of the CGM data
     * checks, and such a result is not stored (#5413). That return has none, a full run has one.
     */
    @Test
    fun `only the return of the CGM data checks has no eventual BG`() {
        val noMeal = MealData(
            carbs = 0.0,
            mealCOB = 0.0,
            slopeFromMaxDeviation = 0.0,
            slopeFromMinDeviation = 0.0,
            lastBolusTime = currentTime - 3600000L,
            lastCarbTime = currentTime - 4 * 3600000L
        )

        val flat = run(noMeal, flatBGsDetected = true)
        assertThat(flat.reason.toString()).contains("CGM data is unchanged")
        assertThat(flat.eventualBG).isNull()
        assertThat(run(noMeal).eventualBG).isNotNull()
    }

    @Test
    fun `COB left after carbs aged out does not poison the prediction blend`() {
        // carbs is summed over a window measured from now, mealCOB comes from the last autosens
        // bucket, so carbs can reach 0 while COB is still on board. mealCOB / 0 used to be Infinity,
        // and (1 - Infinity) * UAMpredBG + Infinity * COBpredBG is NaN.
        val rT = run(
            MealData(
                carbs = 0.0,
                mealCOB = 20.0,
                slopeFromMaxDeviation = 0.0,
                slopeFromMinDeviation = 0.0,
                lastBolusTime = currentTime - 3600000L,
                lastCarbTime = currentTime - 4 * 3600000L
            )
        )

        // Fail loudly if the fixture stopped reaching the blend, otherwise this test would pass for
        // the wrong reason.
        assertThat(rT.console()).contains("minCOBPredBG")
        assertThat(rT.console()).contains("minUAMPredBG")

        assertThat(rT.console()).doesNotContain("avgPredBG: NaN")
        assertThat(rT.insulinReq).isNotNull()
        assertThat(rT.insulinReq!!.isFinite()).isTrue()
    }

    @Test
    fun `non-finite COB aborts the run instead of dosing`() {
        // An infinite mealCOB poisons the carb absorption math and then the minGuardBG blend. The
        // assertion is deliberately not tied to one guard - whichever fires first is fine, the point is
        // that the run stops. Without the aborts, NaN makes every "<" comparison false, so the SMB
        // suppression and the predictive low glucose suspend would be skipped in silence.
        val rT = run(
            MealData(
                carbs = 20.0,
                mealCOB = Double.POSITIVE_INFINITY,
                slopeFromMaxDeviation = 0.0,
                slopeFromMinDeviation = 0.0,
                lastBolusTime = currentTime - 3600000L,
                lastCarbTime = currentTime - 3600000L
            )
        )

        assertThat(rT.reason.toString()).contains("Aborting run:")
        // No temp is running, so the abort must leave the pump alone rather than invent a dose.
        assertThat(rT.rate).isNull()
        assertThat(rT.duration).isNull()
        assertThat(rT.units).isNull()
    }

    @Test
    fun `non-finite COB replaces a running high temp with a neutral temp`() {
        val rT = run(
            MealData(
                carbs = 20.0,
                mealCOB = Double.POSITIVE_INFINITY,
                slopeFromMaxDeviation = 0.0,
                slopeFromMinDeviation = 0.0,
                lastBolusTime = currentTime - 3600000L,
                lastCarbTime = currentTime - 3600000L
            ),
            currentTemp = CurrentTemp(duration = 30, rate = 3.0, minutesrunning = 5)
        )

        assertThat(rT.reason.toString()).contains("Aborting run:")
        assertThat(rT.rate).isEqualTo(1.0) // profile basal, not a zero temp
        assertThat(rT.duration).isEqualTo(30)
    }

    @Test
    fun `setTempBasal falls back to profile basal for a non-finite rate`() {
        // A NaN rate passes both clamps untouched, because every comparison with NaN is false, and
        // DetermineBasalResult turns rT.rate into a real pump command. Zero would be worse than the
        // fallback: it withholds basal for the whole duration.
        val rT = RT(algorithm = APSResult.Algorithm.SMB, runningDynamicIsf = false)

        val result = sut.setTempBasal(Double.NaN, 30, profile(), rT, CurrentTemp(0, 0.0, null))

        assertThat(result.rate).isEqualTo(1.0)
        assertThat(result.rate).isNotEqualTo(0.0)
        assertThat(result.duration).isEqualTo(30)
        assertThat(result.reason.toString()).contains("Setting neutral temp basal")
    }

    /**
     * A zero temp shorter than 30 minutes becomes a 30 minute temp, and the rate has to be the basal
     * that was NOT withheld - issue #5082.
     *
     * The pump is given 30 minutes because a shorter zero temp is not worth setting, so to hold back
     * `durationReq` minutes of basal the rate must deliver the other `30 - durationReq` minutes spread
     * over the whole half hour. oref computes `basal * durationReq / 30`, which is the complement of
     * that, so asking to hold back nearly the whole 30 minutes delivered nearly the whole basal
     * instead - in the one case where the algorithm has just decided a low is coming.
     *
     * The fixture puts the worst case far enough below target to want 29 of the 30 minutes held back,
     * so the correct rate is 1/30 of a 1.0 U/h basal. The inverted form returns 0.97 here.
     */
    @Test
    fun `a zero temp shorter than 30 minutes keeps only the basal that was not withheld`() {
        val rT = runWithSmb()

        // Fail loudly if the fixture stopped reaching the branch, otherwise this test passes for the
        // wrong reason - the >= 30 branch also reports a "30m low temp", but always at 0 U/h.
        assertThat(rT.reason.toString()).contains("30m low temp")

        assertThat(rT.rate).isEqualTo(0.03)
        assertThat(rT.duration).isEqualTo(30)
    }

    /**
     * The SMB path with a worst case below target: BG high and rising, so a bolus is wanted, while
     * enough insulin is already acting that the naive and minIOB predictions land under target and a
     * zero temp is wanted too. That combination is what reaches the low temp branch above; the plain
     * [run] fixture cannot, because it disallows microboluses.
     */
    private fun runWithSmb(): RT {
        val iobs = Array(48) { i ->
            val time = currentTime + i * 5 * 60000L
            IobTotal(
                time = time,
                iob = 1.3,
                activity = 0.0105,
                lastBolusTime = currentTime - 3600000L,
                iobWithZeroTemp = IobTotal(time = time, iob = 1.3, activity = 0.0105)
            )
        }
        return sut.determine_basal(
            glucose_status = glucoseStatus(),
            currenttemp = CurrentTemp(0, 0.0, null),
            iob_data_array = iobs,
            profile = profile().copy(enableSMB_always = true),
            autosens_data = AutosensResult(ratio = 1.0),
            meal_data = MealData(
                carbs = 0.0,
                mealCOB = 0.0,
                slopeFromMaxDeviation = 0.0,
                slopeFromMinDeviation = 0.0,
                lastBolusTime = currentTime - 3600000L,
                lastCarbTime = currentTime - 4 * 3600000L
            ),
            microBolusAllowed = true,
            currentTime = currentTime,
            flatBGsDetected = false,
            dynIsfMode = false
        )
    }

    /** The display copies (RtDetails) are the values of the run itself; they change nothing. */
    @Test
    fun `display details copy the values of the run`() {
        val rt = runWithSmb()
        val d = rt.details!!
        val profile = profile()
        assertThat(d.smbEnabled).isTrue()
        assertThat(d.maxIob).isEqualTo(profile.max_iob)
        assertThat(d.minPredBG).isNotNull()
        assertThat(d.tempBasalPath).isNotNull()
        // IOB 1.3 > COB 0 ÷ IC: the UAM minutes apply
        assertThat(d.smbUamMinutes).isTrue()
        assertThat(d.smbMinutes).isEqualTo(profile.maxUAMSMBBasalMinutes)
        assertThat(d.maxBolus).isEqualTo(sut.round(profile.current_basal * profile.maxUAMSMBBasalMinutes / 60, 1))
        rt.units?.let { assertThat(d.microBolus).isEqualTo(it) }
        // Same input, same result: storing the copies does not change the run
        assertThat(runWithSmb().rate).isEqualTo(rt.rate)
        assertThat(runWithSmb().units).isEqualTo(rt.units)
    }

    /** The SMB hold back values are the ones the low temp of 0.03 U/h was made from. */
    @Test
    fun `display details of the SMB hold back`() {
        val rt = runWithSmb()
        val d = rt.details!!
        // Same result as `a zero temp shorter than 30 minutes keeps only the basal that was not withheld`
        assertThat(rt.rate).isEqualTo(0.03)
        assertThat(rt.duration).isEqualTo(30)
        assertThat(d.microBolusAllowed).isTrue()
        assertThat(d.smbOnAlways).isTrue()
        assertThat(d.maxDelta).isEqualTo(5.0)
        assertThat(d.activity).isNotNull()
        assertThat(d.smbHoldBackInsulin).isNotNull()
        assertThat(d.smbHoldBackMinutes).isEqualTo(29)
        assertThat(d.smbLowTempRate).isEqualTo(rt.rate)
        assertThat(d.keepRule).isNull()
    }

    /** ZT stays at 150 (no insulin activity) and its end is not cut: nothing to show. */
    @Test
    fun `raw prediction is null when the curve was not changed`() {
        val rt = runAt(150.0, 5.0)
        assertThat(rt.details!!.predZtRaw).isNull()
        assertThat(rt.predBGs!!.ZT!!.toSet()).containsExactly(150)
    }

    /** BG 60 falling 5 per 5 min: the IOB curve goes under 39 and is stored as 39. */
    @Test
    fun `raw prediction keeps the values below 39`() {
        val rt = runAt(60.0, -5.0)
        val raw = rt.details!!.predIobRaw!!
        assertThat(raw.min()).isLessThan(39.0)
        assertThat(rt.predBGs!!.IOB!!.min()).isEqualTo(39)
        assertThat(raw.first()).isEqualTo(60.0)
    }

    /** A temp that is close to the request is left running, and the details say so. */
    @Test
    fun `kept running temp is shown`() {
        val rT = RT(algorithm = APSResult.Algorithm.SMB, runningDynamicIsf = false, details = RtDetails())
        val result = sut.setTempBasal(1.0, 30, profile(), rT, CurrentTemp(duration = 30, rate = 1.0, minutesrunning = 0))
        assertThat(result.reason.toString()).contains("no temp required")
        assertThat(result.rate).isNull()
        assertThat(result.duration).isNull()
        val d = result.details!!
        assertThat(d.keepRule).isEqualTo(KeepRule.CLOSE_TO_ASKED)
        assertThat(d.keepAskedRate).isEqualTo(1.0)
        assertThat(d.keepAskedMinutes).isEqualTo(30)
        assertThat(d.keepTempRate).isEqualTo(1.0)
        assertThat(d.keepTempMinutes).isEqualTo(30)

        val changed = sut.setTempBasal(2.0, 30, profile(), RT(algorithm = APSResult.Algorithm.SMB, runningDynamicIsf = false, details = RtDetails()), CurrentTemp(0, 0.0, null))
        assertThat(changed.rate).isEqualTo(2.0)
        assertThat(changed.details!!.keepRule).isNull()
    }

    /** Each enable_smb rule sets only its own flag, and the result is the same as without details. */
    @Test
    fun `enable_smb names the rule that decided`() {
        fun check(profile: OapsProfile, meal: MealData, target: Double, expected: Boolean, flag: (RtDetails) -> Boolean?) {
            val d = RtDetails()
            assertThat(sut.enable_smb(profile, true, meal, target, d)).isEqualTo(expected)
            assertThat(sut.enable_smb(profile, true, meal, target)).isEqualTo(expected)
            assertThat(flag(d)).isTrue()
            val all = listOf(d.smbOnAlways, d.smbOnCob, d.smbOnAfterCarbs, d.smbOnLowTt, d.smbOffHighTt)
            assertThat(all.count { it == true }).isEqualTo(1)
        }
        check(profile().copy(enableSMB_always = true), noMeal(), 100.0, true) { it.smbOnAlways }
        check(profile().copy(enableSMB_with_COB = true), noMeal().copy(mealCOB = 10.0), 100.0, true) { it.smbOnCob }
        check(profile().copy(enableSMB_after_carbs = true), noMeal().copy(carbs = 10.0), 100.0, true) { it.smbOnAfterCarbs }
        check(profile().copy(enableSMB_with_temptarget = true, temptargetSet = true), noMeal(), 80.0, true) { it.smbOnLowTt }
        check(profile().copy(enableSMB_always = true, temptargetSet = true), noMeal(), 140.0, false) { it.smbOffHighTt }

        // No rule: no flag
        val d = RtDetails()
        assertThat(sut.enable_smb(profile(), true, noMeal(), 100.0, d)).isFalse()
        assertThat(listOf(d.smbOnAlways, d.smbOnCob, d.smbOnAfterCarbs, d.smbOnLowTt, d.smbOffHighTt).all { it == null }).isTrue()
    }

    // --- enable_smb and the temp target thresholds ---------------------------------------------

    private fun noMeal() = MealData(
        carbs = 0.0,
        mealCOB = 0.0,
        slopeFromMaxDeviation = 0.0,
        slopeFromMinDeviation = 0.0,
        lastBolusTime = currentTime - 3600000L,
        lastCarbTime = currentTime - 4 * 3600000L
    )

    /** "Enable SMB with temp targets" on, "with high temp targets" off: the common setup for an eating soon target. */
    private fun enableSmbWithTempTarget(targetMgdl: Double): Boolean =
        sut.enable_smb(
            profile = profile().copy(temptargetSet = true, enableSMB_with_temptarget = true, allowSMB_with_high_temptarget = false),
            microBolusAllowed = true,
            meal_data = noMeal(),
            target_bg = targetMgdl
        )

    /**
     * 5.5 mmol/L is 99.09 mg/dL with the 18.01559 factor. It is the normal target, not a high one, and
     * it was 99.0 with the old factor, so it enabled SMB. 5.6 mmol/L is above the normal target and
     * disables SMB, as before.
     */
    @Test
    fun `a 5_5 mmol temp target keeps SMB and 5_6 disables it`() {
        assertThat(enableSmbWithTempTarget(5.5 * Constants.MMOLL_TO_MGDL)).isTrue()
        assertThat(enableSmbWithTempTarget(5.6 * Constants.MMOLL_TO_MGDL)).isFalse()
    }

    /** A 5.5 mmol/L row stored by 3.4, with the 18.0 factor, reads 99.0 and must behave the same. */
    @Test
    fun `a temp target stored with the old factor behaves like the new one`() {
        assertThat(enableSmbWithTempTarget(5.5 * 18.0)).isTrue()
        assertThat(enableSmbWithTempTarget(5.6 * 18.0)).isFalse()
    }

    @Test
    fun `99 mg_dL keeps SMB and 100 disables it`() {
        assertThat(enableSmbWithTempTarget(99.0)).isTrue()
        assertThat(enableSmbWithTempTarget(100.0)).isFalse()
    }
}
