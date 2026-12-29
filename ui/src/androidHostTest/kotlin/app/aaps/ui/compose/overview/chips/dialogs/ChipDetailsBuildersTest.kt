package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.model.CA
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.TT
import app.aaps.core.interfaces.aps.APSResult
import app.aaps.core.interfaces.aps.AutosensData
import app.aaps.core.interfaces.aps.AutosensResult
import app.aaps.core.interfaces.aps.IobTotal
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.aps.OapsProfile
import app.aaps.core.interfaces.aps.Predictions
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.core.interfaces.aps.TempBasalPath
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.nsclient.ProcessedDeviceStatusData
import app.aaps.core.interfaces.overview.graph.BasalGraphData
import app.aaps.core.interfaces.overview.graph.GraphDataPoint
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.pump.PumpInsulin
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.UnitDoubleKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.shared.tests.generatedTextResolver
import app.aaps.ui.UiStrings
import app.aaps.ui.UiStringsValues
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

import java.util.Locale

/** The chip detail builders: numbers in the user's unit, and sums only for the path the algorithm took. */
internal class ChipDetailsBuildersTest {

    /** Formats with a dot, like the English app. */
    private class Formatter : DecimalFormatter {

        private fun f(pattern: String, v: Double) = DecimalFormat(pattern, DecimalFormatSymbols(Locale.US)).format(v)
        override fun to0Decimal(value: Double) = f("0", value)
        override fun to0Decimal(value: Double, unit: String) = to0Decimal(value) + unit
        override fun to1Decimal(value: Double) = f("0.0", value)
        override fun to1Decimal(value: Double, unit: String) = to1Decimal(value) + unit
        override fun to2Decimal(value: Double) = f("0.00", value)
        override fun to2Decimal(value: Double, unit: String) = to2Decimal(value) + unit
        override fun to3Decimal(value: Double) = f("0.000", value)
        override fun to3Decimal(value: Double, unit: String) = to3Decimal(value) + unit
        override fun toPumpSupportedBolus(value: Double, bolusStep: Double) = to2Decimal(value)
        override fun toPumpSupportedBolusWithUnits(value: Double, bolusStep: Double) = to2Decimal(value)
        override fun toPumpSupportedBolusWithUnits(value: PumpInsulin, bolusStep: Double) = ""
        override fun pumpSupportedBolusFormat(bolusStep: Double): NumberFormat = error("not used")
    }

    private val dateUtil: DateUtil = mock<DateUtil>().also {
        whenever(it.timeString(any<Long>())).thenReturn("14:05")
        whenever(it.minAgo(any(), any())).thenReturn("3 min ago")
    }

    private fun source(units: GlucoseUnit, rt: RT? = null, client: Boolean = false): ChipDetailsSource {
        val profileUtil: ProfileUtil = mock()
        whenever(profileUtil.units).thenReturn(units)
        whenever(profileUtil.fromMgdlToUnits(any(), any())).thenAnswer { if (units == GlucoseUnit.MMOL) it.getArgument<Double>(0) / 18.0 else it.getArgument<Double>(0) }
        val loop: Loop = mock()
        val config: Config = mock()
        whenever(config.APS).thenReturn(!client)
        whenever(config.AAPSCLIENT).thenReturn(client)
        whenever(loop.lastRun).thenReturn(rt?.let { r -> Loop.LastRun().also { it.request = mock<APSResult>().also { a -> whenever(a.rawData()).thenReturn(r) } } })
        return ChipDetailsSource(loop, config, mock<ProcessedDeviceStatusData>(), profileUtil, Formatter(), generatedTextResolver("ui" to UiStringsValues::textOf), dateUtil)
    }

    private val preferences: Preferences = mock<Preferences>().also {
        whenever(it.get(DoubleKey.AutosensMin)).thenReturn(0.7)
        whenever(it.get(DoubleKey.AutosensMax)).thenReturn(1.2)
        whenever(it.get(UnitDoubleKey.OverviewLowMark)).thenReturn(72.0)
        whenever(it.get(UnitDoubleKey.OverviewHighMark)).thenReturn(180.0)
    }

    // Target

    private fun target(units: GlucoseUnit) = TargetDetailsBuilder(mock<PersistenceLayer>(), mock<ProfileFunction>(), dateUtil, source(units))

    @Test
    fun `target sum in mg-dL adds up`() {
        // (100 − 60) ÷ 1.25 + 60 = 92
        val a = target(GlucoseUnit.MGDL).adjustment(100.0, 92.0, 1.25)
        assertThat(listOf(a.profileTarget, a.fixed, a.ratio, a.algorithmTarget, a.floorTarget)).containsExactly("100", "60", "1.25", "92", "80").inOrder()
        assertThat(a.approx).isFalse()
    }

    @Test
    fun `target sum in mmol-L uses 3_3`() {
        val a = target(GlucoseUnit.MMOL).adjustment(100.0, 92.0, 1.25)
        assertThat(a.fixed).isEqualTo("3.3")
        assertThat(a.profileTarget).isEqualTo("5.6")
        assertThat(a.algorithmTarget).isEqualTo("5.1")
        assertThat(a.bgUnit).isEqualTo("mmol/L")
    }

    @Test
    fun `target held at 80 shows the floor as max, not approx`() {
        // (90 − 60) ÷ 2.0 + 60 = 75, raised to the lowest target 80: max( 80 , 75 ) = 80
        val a = target(GlucoseUnit.MGDL).adjustment(90.0, 80.0, 2.0)
        assertThat(a.floored).isTrue()
        assertThat(a.sumTarget).isEqualTo("75")
        assertThat(a.algorithmTarget).isEqualTo("80")
        assertThat(a.approx).isFalse()
    }

    @Test
    fun `target scale shows the moved range of the run`() {
        val a = target(GlucoseUnit.MGDL).adjustment(100.0, 92.0, 1.25, minBgMgdl = 84.0, maxBgMgdl = 100.0)
        assertThat(listOf(a.minBg, a.maxBg)).containsExactly("84", "100").inOrder()
        assertThat(a.rangeStart!!).isLessThan(a.rangeEnd!!)
        assertThat(target(GlucoseUnit.MGDL).adjustment(100.0, 92.0, 1.25).rangeStart).isNull()
    }

    // ISF

    private val dynDetails = RtDetails(
        tdd1D = 36.0, tdd7D = 25.6, tddLast24H = 38.2, tddLast4H = 4.0, tddLast8to4H = 4.0, tddWeighted = 30.0,
        adjustmentFactor = 100, profileMultiplier = 1.0, insulinDivisor = 65, dynIsfBg = 120.0
    )

    private fun isf(units: GlucoseUnit) = IsfDetailsBuilder(mock(), mock(), mock(), source(units))

    @Test
    fun `isf sum in mg-dL uses 1800 and the stored inputs`() {
        val d = isf(GlucoseUnit.MGDL).dynamic(dynDetails, 57.6)!!
        assertThat(d.k).isEqualTo("1800")
        assertThat(d.divisor).isEqualTo("65")
        assertThat(d.bg).isEqualTo("120")
        assertThat(d.adjustment).isEqualTo("1.00")
        assertThat(d.profileFactor).isEqualTo("1.00")
        // 8 h weighted: (1.4 × 4 + 0.6 × 4) × 3 = 24
        assertThat(d.tddLast8h.text).isEqualTo("24.0 U")
        assertThat(d.isf).isEqualTo("58")
        assertThat(d.dosingIsf).isNull()
    }

    @Test
    fun `isf sum shows adjustment and profile percent as two terms`() {
        val d = isf(GlucoseUnit.MGDL).dynamic(dynDetails.copy(adjustmentFactor = 80, profileMultiplier = 1.2), 57.6)!!
        assertThat(d.adjustment).isEqualTo("0.80")
        assertThat(d.profileFactor).isEqualTo("1.20")
    }

    @Test
    fun `dosing isf is marked on the curve at the bg it was made from`() {
        // 1800 ÷ ( 30 × ln( 120 ÷ 65 + 1 ) ) = 57.4: the same BG as the run gives the same point
        val d = isf(GlucoseUnit.MGDL).dynamic(dynDetails.copy(insulinReqSens = 57.4), 57.6)!!
        assertThat(d.dosingIsf).isEqualTo("57")
        assertThat(d.curve.dosing!!.x).isWithin(0.01f).of(d.curve.current.x)
    }

    @Test
    fun `without dynamic isf the dosing isf is profile isf over the ratio`() {
        val f = isf(GlucoseUnit.MGDL).fixed(50.0, 1.25, 40.0)!!
        assertThat(listOf(f.profileIsf, f.ratio, f.isf)).containsExactly("50", "1.25", "40").inOrder()
        assertThat(f.approx).isFalse()
        assertThat(isf(GlucoseUnit.MGDL).fixed(50.0, 1.25, 42.0)!!.approx).isTrue()
        assertThat(isf(GlucoseUnit.MGDL).fixed(50.0, null, 40.0)).isNull()
    }

    @Test
    fun `isf sum in mmol-L uses 100 and divisor over 18`() {
        val d = isf(GlucoseUnit.MMOL).dynamic(dynDetails, 57.6)!!
        assertThat(d.k).isEqualTo("100")
        assertThat(d.divisor).isEqualTo("3.6")
        assertThat(d.isf).isEqualTo("3.2")
    }

    @Test
    fun `isf sum is hidden when an input is missing`() {
        assertThat(isf(GlucoseUnit.MGDL).dynamic(dynDetails.copy(tddWeighted = null), 57.6)).isNull()
    }

    @Test
    fun `average isf is sum over count`() {
        val a = isf(GlucoseUnit.MGDL).average(listOf(1L to 50.0, 2L to 60.0, 3L to 70.0), 3L)!!
        assertThat(listOf(a.sum, a.count, a.averageIsf, a.nowIsf)).containsExactly("180", "3", "60", "70").inOrder()
        assertThat(a.approx).isFalse()
    }

    @Test
    fun `average isf in mmol-L gets approx when the rounded sum does not give it`() {
        // 5.0 + 5.5 + 5.6 mmol/L = 16.1, shown as 16; 16 ÷ 3 = 5.3, the average 5.37 is 5.4
        val a = isf(GlucoseUnit.MMOL).average(listOf(1L to 90.0, 2L to 99.0, 3L to 100.8), 3L)!!
        assertThat(a.sum).isEqualTo("16")
        assertThat(a.averageIsf).isEqualTo("5.4")
        assertThat(a.approx).isTrue()
    }

    // Autosens

    private fun autosens(units: GlucoseUnit = GlucoseUnit.MGDL) = AutosensDetailsBuilder(mock<IobCobCalculator>(), mock(), preferences, mock(), mock<AAPSLogger>(), source(units))

    private val tddDetails = RtDetails(tddLast24H = 30.0, tdd7D = 25.0, carbsLast24H = 200.0, carbs7D = 200.0, carbs7DAllDaysHaveCarbs = true, adjustSensitivity = true)

    @Test
    fun `dynamic isf ratio is shown when it is the ratio the algorithm used`() {
        val t = autosens().tdd(tddDetails, 1.2)!!
        assertThat(listOf(t.insulinRatio, t.carbsRatio, t.carbsFactor, t.algorithmRatio)).containsExactly("1.20", "1.00", "1.00", "1.20").inOrder()
        // The dynamic ISF ratio is not limited by autosens min and max: no band
        assertThat(t.scale.bandStart).isNull()
    }

    @Test
    fun `dynamic isf ratio is hidden when the algorithm used another ratio, e g a temp target`() {
        assertThat(autosens().tdd(tddDetails, 0.8)).isNull()
    }

    @Test
    fun `dynamic isf ratio is hidden with adjust sensitivity off`() {
        assertThat(autosens().tdd(tddDetails.copy(adjustSensitivity = false), 1.0)).isNull()
    }

    @Test
    fun `the source of the algorithm ratio is named`() {
        val b = autosens()
        assertThat(b.ratioSource(RT(runningDynamicIsf = true, details = RtDetails(adjustSensitivity = true)), true, null)).isEqualTo(AutosensDetailsBuilder.RatioSource.TDD)
        assertThat(b.ratioSource(RT(runningDynamicIsf = true, details = RtDetails(adjustSensitivity = false)), true, null)).isEqualTo(AutosensDetailsBuilder.RatioSource.DYN_NO_ADJUST)
        assertThat(b.ratioSource(RT(runningDynamicIsf = false, sensitivityRatio = 1.0), false, 1.0)).isEqualTo(AutosensDetailsBuilder.RatioSource.AUTOSENS_OFF)
        assertThat(b.ratioSource(RT(runningDynamicIsf = false, sensitivityRatio = 0.8), true, 1.1)).isEqualTo(AutosensDetailsBuilder.RatioSource.TEMP_TARGET)
        assertThat(b.ratioSource(RT(runningDynamicIsf = false, sensitivityRatio = 1.1), true, 1.1)).isEqualTo(AutosensDetailsBuilder.RatioSource.AUTOSENS)
    }

    @Test
    fun `the real deviations are found back from the list with the added zeros`() {
        // 30 values of 96: oref1 adds round((1 − 30/96) × 18) = 12 zeros, 30 of 288: 16 zeros
        assertThat(AutosensDetailsBuilder.realValues(42, 96)).isEqualTo(30)
        assertThat(AutosensDetailsBuilder.realValues(46, 288)).isEqualTo(30)
        // No data at all: 18 zeros; a full window: no zeros
        assertThat(AutosensDetailsBuilder.realValues(18, 96)).isEqualTo(0)
        assertThat(AutosensDetailsBuilder.realValues(96, 96)).isEqualTo(96)
    }

    @Test
    fun `the autosens band is drawn only when the algorithm uses autosens`() {
        val points = listOf(0L to 1.0, 1L to 1.1)
        assertThat(autosens().history(points, points, 1L, showBand = false)!!.showBand).isFalse()
        assertThat(autosens().history(points, points, 1L)!!.showBand).isTrue()
    }

    @Test
    fun `autosens marks the period the plugin used, also on a tie`() {
        val data: AutosensData = mock()
        // Equal ratios: oref1 takes the 24 h one
        whenever(data.autosensResult).thenReturn(
            AutosensResult(ratio = 1.1, median8h = 0.5, median24h = 0.5, ratio8h = 1.1, ratio24h = 1.1, hoursUsed = 24, sensUsed = 50.0, maxDailyBasal = 1.0)
        )
        val c = autosens().calc(data, isfIsAverage = false)!!
        assertThat(c.period8h.used).isFalse()
        assertThat(c.period24h.used).isTrue()
    }

    @Test
    fun `autosens shows the clamp and the data part as steps, approx only for rounding`() {
        val data: AutosensData = mock()
        // 1.30 held to 1.20, then 50 % of it: 0.5 × ( 1.20 − 1 ) + 1 = 1.10
        whenever(data.autosensResult).thenReturn(
            AutosensResult(ratio = 1.1, median8h = 0.5, median24h = 0.5, ratio8h = 1.3, ratio24h = 1.4, hoursUsed = 8, sensUsed = 50.0, maxDailyBasal = 1.0, dataFactor = 0.5)
        )
        val c = autosens().calc(data, isfIsAverage = false)!!
        assertThat(listOf(c.picked, c.clampedBy, c.clamped, c.dataFactor)).containsExactly("1.30", "1.20", "1.20", "0.50").inOrder()
        assertThat(c.clampedAtMin).isFalse()
        assertThat(c.approx).isFalse()
    }

    @Test
    fun `carbs not used in the tdd ratio get a reason`() {
        val t = autosens().tdd(tddDetails.copy(carbs7DAllDaysHaveCarbs = false), 1.2)!!
        assertThat(t.carbsRatio).isEmpty()
        assertThat(t.carbsNote).isNotEmpty()
        assertThat(t.insulinNote).isEmpty()
    }

    @Test
    fun `too little data is named`() {
        val data: AutosensData = mock()
        whenever(data.autosensResult).thenReturn(
            AutosensResult(ratio = 1.06, median8h = 0.5, median24h = 0.5, ratio8h = 1.12, ratio24h = 1.12, sensUsed = 50.0, maxDailyBasal = 1.0, dataFactor = 0.5)
        )
        val c = autosens().calc(data, isfIsAverage = false)!!
        assertThat(c.dataNote).isEqualTo("Too little data: 50% of the ratio used")
        // With the deviations stored: ( 2.5 h − 1 h ) ÷ 3 h = 50 %
        whenever(data.autosensResult).thenReturn(
            AutosensResult(
                ratio = 1.06, median8h = 0.5, median24h = 0.5, ratio8h = 1.12, ratio24h = 1.12, sensUsed = 50.0, maxDailyBasal = 1.0, dataFactor = 0.5,
                deviations8h = DoubleArray(30), deviations24h = DoubleArray(30)
            )
        )
        val used = autosens().calc(data, isfIsAverage = false)!!.dataUsed!!
        assertThat(listOf(used.usedHours, used.startLabel, used.spanLabel, used.used)).containsExactly("2.5 h", "1 h", "3 h", "50%").inOrder()
        assertThat(used.usedFull).isFalse()
        // The data part is its own step: 0.50 × ( 1.12 − 1 ) + 1 = 1.06, so no "≈"
        assertThat(c.dataFactor).isEqualTo("0.50")
        assertThat(c.approx).isFalse()
        assertThat(c.isfIsAverage).isFalse()
    }

    @Test
    fun `autosens sums are hidden for a result that is not from oref1`() {
        val data: AutosensData = mock()
        whenever(data.autosensResult).thenReturn(AutosensResult(ratio = 1.1))
        assertThat(autosens().calc(data)).isNull()
    }

    @Test
    fun `oref1 sums show the stored periods`() {
        val data: AutosensData = mock()
        // 1 + 0.5 × 12 ÷ 50 ÷ 1.0 = 1.12
        whenever(data.autosensResult).thenReturn(
            AutosensResult(
                ratio = 1.12, median8h = 0.5, median24h = 0.0, ratio8h = 1.12, ratio24h = 1.0, hoursUsed = 24, sensUsed = 50.0, maxDailyBasal = 1.0,
                dataFactor = 1.0, deviations8h = doubleArrayOf(0.0, 0.5, 1.0), deviations24h = doubleArrayOf(-1.0, 0.0, 1.0)
            )
        )
        val c = autosens().calc(data)!!
        assertThat(c.period8h.ratio).isEqualTo("1.12")
        assertThat(c.period8h.approx).isFalse()
        assertThat(c.autosensRatio).isEqualTo("1.12")
        // min(1.12, 1.00) = 1.00 but the result is 1.12: does not add up, so "≈"
        assertThat(c.approx).isTrue()
        assertThat(c.deviations.period24h.positive).hasSize(3)
    }

    // Temp basal

    private fun tbr(units: GlucoseUnit = GlucoseUnit.MGDL, client: Boolean = false) = TbrDetailsBuilder(mock(), mock(), preferences, mock(), source(units, client = client), autosens(units))

    private fun rt(details: RtDetails?, rate: Double? = null, duration: Int? = null, units: Double? = null) = RT(
        runningDynamicIsf = false, eventualBG = 180.0, targetBG = 100.0, rate = rate, duration = duration, units = units, details = details
    ).also { it.bg = 120.0; it.reason.append("reason text") }

    /** A run: the temp after the constraints and what was really set. */
    private fun run(rt: RT, tempSet: Boolean = true, smbGiven: Double? = null, profile: OapsProfile? = null, rate: Double? = rt.rate, duration: Int? = rt.duration) =
        LoopRunInfo(rt = rt, time = 0L, tempRate = rate, tempDuration = duration, tempSet = tempSet, smbGiven = smbGiven, oapsProfile = profile)

    private val highTemp = RtDetails(
        algorithmBasal = 1.0, minPredBG = 160.0, insulinReqSens = 50.0, insulinReqUncapped = 1.2, maxIobLimited = false,
        requestedRate = 3.4, maxSafeBasal = 2.0, tempBasalPath = TempBasalPath.HIGH_TEMP, minGuardBG = 120.0, threshold = 70.0
    )

    @Test
    fun `high temp path shows both steps and what max basal cut`() {
        val s = tbr().build(run(rt(highTemp, rate = 2.0, duration = 30)), 1.0, null, null)
        // No SMB part in this run: the run decided after the IOB check
        assertThat(s.calc!!.situation).isEqualTo(TbrSituation.HIGH_NO_SMB)
        assertThat(s.decisionAt).isEqualTo(TbrDecisionAt.IOB)
        assertThat(s.decisionTone).isEqualTo(DecisionTone.BASAL)
        val needed = s.calc!!.needed!!
        // (160 − 100) ÷ 50 = 1.20
        assertThat(listOf(needed.lowest, needed.target, needed.isf, needed.insulinReq)).containsExactly("160", "100", "50", "1.20").inOrder()
        assertThat(needed.approx).isFalse()
        // 1.00 + 1.20 × 2 = 3.40, then max( 0 , min( 3.40 , 2.00 ) ) = 2.00, sent as 2.00
        val r = s.calc!!.rate!!
        assertThat(listOf(r.basal, r.needed, r.raw, r.maxBasal, r.clamped, r.pump)).containsExactly("1.00", "1.20", "3.40", "2.00", "2.00", "2.00").inOrder()
        assertThat(listOf(r.cut, r.raised, r.rawApprox)).containsExactly(true, false, false).inOrder()
        assertThat(s.rateBars!!.pumpRateFraction).isLessThan(s.rateBars!!.askedRateFraction)
        assertThat(s.notGiven!!.amount).isEqualTo("0.70 U")
        assertThat(s.smbLowTemp).isNull()
        // The calculation explains the result: no reason text
        assertThat(s.reason).isEmpty()
        assertThat(s.tempSet).isTrue()
        // The run time is in the loop timer, not in the top lines
        assertThat(s.timer!!.runText).isEqualTo("Loop run 14:05")
    }

    @Test
    fun `a temp that was not set is a suggestion and has no new segment`() {
        val s = tbr().build(run(rt(highTemp, rate = 2.0, duration = 30), tempSet = false), 1.0, null, basalGraph)
        assertThat(s.tempSet).isFalse()
        assertThat(s.tempBar).isNotNull()
        assertThat(s.basal!!.newTempY).isNull()
    }

    @Test
    fun `a set temp draws the new segment from the loop run`() {
        val s = tbr().build(run(rt(highTemp, rate = 2.0, duration = 30)), 1.0, null, basalGraph)
        assertThat(s.basal!!.newTempY).isNotNull()
        assertThat(s.basal!!.newTempDuration).isEqualTo("30 min")
    }

    @Test
    fun `the bar shows the rate after the constraints`() {
        val s = tbr().build(run(rt(highTemp, rate = 2.0, duration = 30), rate = 1.8), 1.0, null, null)
        assertThat(s.tempBar!!.text).isEqualTo("1.80 · 30m")
        // The last step of the sum: the rate the pump got
        assertThat(s.calc!!.rate!!.pump).isEqualTo("1.80")
    }

    @Test
    fun `a cancel is not a zero temp`() {
        val s = tbr().build(run(rt(RtDetails(algorithmBasal = 1.0), rate = 0.0, duration = 0)), 1.0, null, null)
        assertThat(s.cancelled).isTrue()
        assertThat(s.tempBar).isNull()
        assertThat(s.state!!.title).isEqualTo("Temp cancelled")
        // No stored path: no calculation, the reason text instead
        assertThat(s.calc).isNull()
        assertThat(s.reason).isEqualTo("reason text")
        // The basal runs: blue, not red
        assertThat(s.decisionTone).isEqualTo(DecisionTone.BASAL)
    }

    private val smbDetails = highTemp.copy(tempBasalPath = TempBasalPath.SMB_LOW_TEMP, requestedRate = 1.6, naiveEventualBG = 60.0, minIOBPredBG = 80.0, maxBolus = 0.3)

    @Test
    fun `smb path with an smb given shows the low temp in red`() {
        val s = tbr().build(run(rt(smbDetails, rate = 0.0, duration = 30, units = 0.3), smbGiven = 0.3), 1.0, null, null)
        assertThat(s.smbLowTemp!!.lowTempSet).isTrue()
        assertThat(s.smbLowTemp!!.belowTarget).isTrue()
        // No hold back minutes stored: under 30 min, the lower rate
        assertThat(s.calc!!.situation).isEqualTo(TbrSituation.SMB_LOW)
        assertThat(s.decisionAt).isEqualTo(TbrDecisionAt.SMB)
        assertThat(s.decisionTone).isEqualTo(DecisionTone.STOP)
        assertThat(s.tempBar!!.text).isEqualTo("0.00 · 30m")
        assertThat(s.notGiven).isNull()
        assertThat(s.state!!.reason).isEqualTo("With the SMB, basal is held back.")
        assertThat(s.reason).isEmpty()
    }

    @Test
    fun `high temp after an smb shows no not given part`() {
        val s = tbr().build(run(rt(highTemp, rate = 2.0, duration = 30, units = 0.4), smbGiven = 0.4), 1.0, null, null)
        assertThat(s.notGiven).isNull()
        assertThat(s.rateBars!!.pumpRateFraction).isLessThan(s.rateBars!!.askedRateFraction)
    }

    @Test
    fun `high temp path without a temp sent still shows the calculation`() {
        val s = tbr().build(run(rt(highTemp)), 1.0, null, null)
        assertThat(s.calc!!.needed).isNotNull()
        // Nothing was sent: no pump step
        assertThat(s.calc!!.rate!!.pump).isNull()
        assertThat(s.reason).isEmpty()
    }

    @Test
    fun `the rate without smb is what the algorithm would set with smb off`() {
        fun noSmb(d: RtDetails) = tbr().build(run(rt(d, rate = 0.0, duration = 30), smbGiven = 0.3), 1.0, null, basalGraph).basal!!.noSmbRate
        // BG lower than expected: profile basal. "≈": setTempBasal may keep the running temp, which is not stored
        assertThat(noSmb(smbDetails.copy(minDelta = -2.0, expectedDelta = 1.0))).isEqualTo("≈ 1.00")
        // min(eventual 180, minPredBG 160) below max BG 200: in range, profile basal
        assertThat(noSmb(smbDetails.copy(minDelta = 2.0, expectedDelta = 1.0, maxBg = 200.0))).isEqualTo("≈ 1.00")
        // Else basal + 2 × needed, up to max basal
        assertThat(noSmb(smbDetails.copy(minDelta = 2.0, expectedDelta = 1.0, maxBg = 150.0, requestedRate = 3.4))).isEqualTo("≈ 2.00")
    }

    @Test
    fun `E2 the rate without smb uses max basal on the basal branch and the set rate on the same high temp`() {
        // Basal 2.5 above max basal 2.0: setTempBasal cuts it
        val basal = tbr().build(run(rt(smbDetails.copy(algorithmBasal = 2.5, minDelta = -2.0, expectedDelta = 1.0), rate = 0.0, duration = 30)), 1.0, null, basalGraph)
        assertThat(basal.basal!!.noSmbRate).isEqualTo("≈ 2.00")
        // The SMB part set no low temp: with SMB off the run sets the same temp, exactly the rate that was set
        val high = smbDetails.copy(tempBasalPath = TempBasalPath.HIGH_TEMP, minDelta = 2.0, expectedDelta = 1.0, maxBg = 150.0)
        val same = tbr().build(run(rt(high, rate = 1.8, duration = 30)), 1.0, null, basalGraph)
        assertThat(same.basal!!.noSmbRate).isEqualTo("1.80")
    }

    /** The run of M1: SMB ran and set the high temp, but without SMB the delta check would set the basal. */
    private val m1 = highTemp.copy(
        minPredBG = 115.0, insulinReqUncapped = 0.3, requestedRate = 1.6, maxBolus = 0.3, microBolus = 0.1, bolusIncrement = 0.1,
        minDelta = -2.0, expectedDelta = 0.5, maxBg = 120.0, naiveEventualBG = 130.0, minIOBPredBG = 115.0
    )

    @Test
    fun `M1 the rate without smb is the basal when the basal branch would have been taken`() {
        val s = tbr().build(run(rt(m1, rate = 1.6, duration = 30).also { it.eventualBG = 140.0; it.insulinReq = 0.3 }), 1.0, null, basalGraph)
        assertThat(s.basal!!.noSmbRate).isEqualTo("≈ 1.00")
        // With SMB the run made the high temp sum
        assertThat(s.calc!!.situation).isEqualTo(TbrSituation.HIGH_WITH_SMB)
    }

    @Test
    fun `M2 with smb takes the sign from the numbers and says what really happened`() {
        // avg(75, 85) = 80 < 100, but the SMB is 0: no low temp, the high temp of the sum
        val below = highTemp.copy(naiveEventualBG = 75.0, minIOBPredBG = 85.0, maxBolus = 0.3, microBolus = 0.0, bolusIncrement = 0.1, requestedRate = 1.1)
        val low = tbr().build(run(rt(below, rate = 1.1, duration = 30).also { it.insulinReq = 0.05 }), 1.0, null, null).smbLowTemp!!
        assertThat(low.belowTarget).isTrue()
        assertThat(low.lowTempSet).isFalse()
        assertThat(low.note).isEqualTo("No low temp: the SMB is smaller than one pump step.")
        // M1: the high temp 1.60 is not the same as without SMB (the basal)
        val m1Low = tbr().build(run(rt(m1, rate = 1.6, duration = 30).also { it.eventualBG = 140.0; it.insulinReq = 0.3 }), 1.0, null, null).smbLowTemp!!
        assertThat(m1Low.belowTarget).isFalse()
        assertThat(m1Low.lowTempSet).isFalse()
    }

    @Test
    fun `M5 the smb low temp shows nothing as not given`() {
        val d = smbDetails.copy(requestedRate = 5.0, maxSafeBasal = 4.0)
        val s = tbr().build(run(rt(d, rate = 0.0, duration = 30), smbGiven = null), 1.0, null, null)
        assertThat(s.notGiven).isNull()
    }

    @Test
    fun `E1 needed not used on the rising path uses the low formula and marks the dynamic isf`() {
        val d = RtDetails(algorithmBasal = 1.0, minPredBG = 160.0, sens = 50.0, thresholdMinBg = 90.0, basalRising = true, minDelta = 2.0, expectedDelta = 1.0)
        val r = rt(d, rate = 1.0, duration = 30).also { it.eventualBG = 80.0; it.runningDynamicIsf = true }
        val needed = tbr().needed(r)!!
        // 2 × min(0, (80 − 100) ÷ 50) = −0.80
        assertThat(needed.lowPath).isTrue()
        assertThat(needed.insulinReq).isEqualTo("-0.80")
        assertThat(needed.isf).isEqualTo("≈ 50")
        assertThat(tbr().neededUnits(r)).isEqualTo(-0.8)
    }

    @Test
    fun `E4 a stored value that is not on the drawn line is not put on a point with another value`() {
        val r = rt(highTemp.copy(minIOBGuardBG = 125.0)).also { it.predBGs = Predictions(IOB = listOf(150, 140, 130)) }
        val ring = tbr().prediction(r, 0L)!!.markers.single { it.kind == MarkerKind.LOWEST }
        assertThat(ring.value).isEqualTo("125")
        assertThat(ring.offLine).isTrue()
        assertThat(ring.point.x).isEqualTo(1f)
    }

    @Test
    fun `E6 a BG value below 0 puts the bars on a 0 line`() {
        val d = RtDetails(naiveEventualBG = -40.0, minDelta = 2.0)
        val rt = smbRt(d).also { it.predBGs = Predictions(IOB = listOf(150, 140)) }
        val bars = tbr().eventualSum(rt, d)!!.bars!!
        // naive is left of 0, naive + dev (eventual BG 180) right of it
        assertThat(bars.zero).isGreaterThan(0f)
        assertThat(bars.naive).isLessThan(bars.zero)
        assertThat(bars.naiveDev).isGreaterThan(bars.zero)
    }

    @Test
    fun `E7 a client marks the basal it does not know exactly`() {
        val d = RtDetails(algorithmBasal = 1.0, minGuardBG = 60.0, threshold = 70.0, sens = 50.0, lowGuardZeroTemp = true, worstCaseInsulinReq = 0.8, zeroTempMinutes = 60)
        val s = tbr(client = true).build(run(rt(d, rate = 0.0, duration = 60).also { it.sensitivityRatio = 1.0 }), 1.0, null, null)
        // The minutes are worked out from the client's own profile basal: "≈"
        val m = s.calc!!.minutes!!
        assertThat(m.basal).isEqualTo("≈ 1.00")
        assertThat(m.approx).isTrue()
        assertThat(s.basalSum!!.approx).isTrue()
    }

    @Test
    fun `E8 the target popup names the lowest target when it holds the target up`() {
        // min 70, max 90, ratio 1.3: min 68, max 83, target held at 80 (middle 75.5)
        assertThat(tbr().targetInfo(80.0, 68.0, 83.0)).isEqualTo("Target 80: the lowest target the loop allows. The middle of min BG 68 and max BG 83 is lower.")
        assertThat(tbr().targetInfo(100.0, 90.0, 110.0)).isEqualTo("Target 100: the middle of min BG 90 and max BG 110, your target range.")
    }

    @Test
    fun `the state box names the path`() {
        fun state(d: RtDetails, rate: Double = 1.0) = tbr().build(run(rt(d, rate = rate, duration = 30)), 1.0, null, null).state!!
        assertThat(state(RtDetails(algorithmBasal = 1.0, basalInRange = true)).title).isEqualTo("Profile basal · 1.00 U/h · 30 min")
        assertThat(state(RtDetails(algorithmBasal = 1.0, basalInRange = true)).reason).isEqualTo("Eventual BG or Pred ↓ is below max BG: in range.")
        assertThat(state(RtDetails(algorithmBasal = 1.0, basalIobAboveMax = true)).reason).isEqualTo("IOB is above max IOB.")
        assertThat(state(highTemp, rate = 2.0).title).isEqualTo("High temp · 2.00 U/h · 30 min")
        assertThat(state(highTemp, rate = 0.5).reason).isEqualTo("The insulin needed is below 0.")
        assertThat(state(RtDetails(algorithmBasal = 1.0, lowGuardZeroTemp = true), rate = 0.0).tone).isEqualTo(StateTone.BAD)
    }

    @Test
    fun `needed is worked out for a path that returned before it`() {
        // In range with SMB off: the run did not make insulinReq
        val d = RtDetails(algorithmBasal = 1.0, minPredBG = 160.0, sens = 50.0, basalInRange = true)
        val needed = tbr().needed(rt(d, rate = 1.0, duration = 30))!!
        assertThat(needed.insulinReq).isEqualTo("1.20")
        assertThat(needed.approx).isTrue()
    }

    @Test
    fun `pred low shows the branch of the algorithm`() {
        val d = highTemp.copy(
            minIOBPredBG = 150.0, minCOBPredBG = 170.0, minZTUAMPredBG = 140.0, blendedMinPredBG = 158.0, carbsEntered = true, carbsFraction = 0.6,
            guardUsesUam = true, minPredBGMix = 170.0, avgPredBG = 165.0, minPredBG = 160.0, maxCOBPredBG = 160.0
        )
        val p = tbr().build(run(rt(d, rate = 2.0, duration = 30)), 1.0, null, null).calc!!.needed!!.predLow!!
        assertThat(p.branch).isEqualTo(PredLowBranch.IOB_COB_BLEND)
        // Each max() and min() as bars, the value taken marked
        assertThat(p.branchStep.bars.map { it.term to it.value }).containsExactly(PredLowTerm.IOB to "150", PredLowTerm.COB to "170", PredLowTerm.BLEND to "158").inOrder()
        assertThat(p.branchStep.bars.map { it.used }).containsExactly(false, true, false).inOrder()
        assertThat(listOf(p.branchStep.result, p.avgStep.result, p.cobStep!!.result, p.lowestStep.result, p.minPred))
            .containsExactly("170", "165", "160", "160", "160").inOrder()
        assertThat(p.avgStep.bars.map { it.value }).containsExactly("170", "165").inOrder()
        // One BG scale: a higher value is further right
        assertThat(p.branchStep.bars[1].fraction).isGreaterThan(p.branchStep.bars[0].fraction)
        assertThat(listOf(p.carbsShare, p.restShare)).containsExactly("60%", "40%").inOrder()
    }

    @Test
    fun `pred low shows where the average comes from`() {
        val d = highTemp.copy(
            minIOBPredBG = 150.0, minCOBPredBG = 170.0, carbsEntered = true, guardUsesUam = false, minPredBGMix = 170.0, avgPredBG = 165.0
        )
        // COB without UAM: ( IOB end 140 + COB end 190 ) ÷ 2 = 165
        val r = rt(d, rate = 2.0, duration = 30).also { it.predBGs = Predictions(IOB = listOf(150, 140), COB = listOf(150, 190)) }
        val a = tbr().build(run(r), 1.0, null, null).calc!!.needed!!.predLow!!.average!!
        assertThat(a.parts.map { it.second }).containsExactly("140", "190").inOrder()
        assertThat(listOf(a.half, a.approx)).containsExactly(true, false).inOrder()
        assertThat(a.value).isEqualTo("165")
        assertThat(a.raise).isNull()
        // A stored average the shown ends do not give: about
        val off = rt(d.copy(avgPredBG = 168.0), rate = 2.0, duration = 30).also { it.predBGs = r.predBGs }
        assertThat(tbr().build(run(off), 1.0, null, null).calc!!.needed!!.predLow!!.average!!.approx).isTrue()
    }

    @Test
    fun `other path shows only the reason`() {
        val s = tbr().build(run(rt(RtDetails(algorithmBasal = 1.0, maxSafeBasal = 2.0), rate = 0.0, duration = 30)), 1.0, null, null)
        assertThat(s.calc).isNull()
        assertThat(s.reason).isEqualTo("reason text")
    }

    @Test
    fun `max iob limit is a step of the sum and the rate uses the limited insulin`() {
        val s = tbr().build(run(rt(highTemp.copy(maxIobLimited = true), rate = 2.0, duration = 30).also { it.insulinReq = 0.4 }), 1.0, null, null)
        assertThat(s.calc!!.needed?.insulinReq).isEqualTo("1.20")
        assertThat(s.calc!!.needed?.maxIobCap).isEqualTo("0.40")
        assertThat(s.calc!!.rate?.needed).isEqualTo("0.40")
    }

    @Test
    fun `max iob limit without the limited insulin shows no sum`() {
        val s = tbr().build(run(rt(highTemp.copy(maxIobLimited = true), rate = 2.0, duration = 30)), 1.0, null, null)
        assertThat(s.calc!!.needed).isNull()
        assertThat(s.calc!!.rate).isNull()
    }

    @Test
    fun `algorithm basal is profile basal times the ratio`() {
        val s = tbr().build(run(rt(highTemp, rate = 2.0, duration = 30).also { it.sensitivityRatio = 1.0 }), 1.0, null, null, AutosensDetailsBuilder.RatioSource.TDD)
        assertThat(listOf(s.basalSum?.profile, s.basalSum?.ratio, s.basalSum?.algorithm, s.basalSum?.ratioLabel)).containsExactly("1.00", "1.00", "1.00", "TDD ratio").inOrder()
        assertThat(s.basalSum?.approx).isFalse()
    }

    @Test
    fun `client without details shows the bars only`() {
        val s = tbr().build(run(RT(runningDynamicIsf = false, rate = 1.5, duration = 30)), 1.0, null, null)
        assertThat(s.algorithmBasal).isNull()
        assertThat(s.maxBasal).isEmpty()
        assertThat(s.calc).isNull()
        assertThat(s.maxBasalSource).isNull()
    }

    @Test
    fun `no profile and no loop run show no made up basal`() {
        val s = tbr().build(null, null, null, null)
        assertThat(s.profileBasal).isNull()
        assertThat(s.lines.map { it.text }).containsExactly("No data yet")
    }

    @Test
    fun `max basal source line on the master`() {
        val p: OapsProfile = mock()
        whenever(p.max_basal).thenReturn(2.0)
        whenever(p.max_daily_safety_multiplier).thenReturn(3.0)
        whenever(p.max_daily_basal).thenReturn(0.8)
        whenever(p.current_basal_safety_multiplier).thenReturn(4.0)
        whenever(p.current_basal).thenReturn(0.6)
        val s = tbr().build(run(rt(highTemp), profile = p), 0.6, null, null)
        val m = s.maxBasalSource!!
        assertThat(listOf(m.allowed, m.dailyFactor, m.maxDaily, m.fromDaily, m.currentFactor, m.current, m.fromCurrent, m.result))
            .containsExactly("2.00", "3", "0.80", "2.40", "4", "0.60", "2.40", "2.00").inOrder()
        // The max basal allowed is the smallest: it is the one used
        assertThat(m.used).isEqualTo(0)
    }

    @Test
    fun `naive line uses the isf the algorithm used for it`() {
        val r = rt(highTemp.copy(naiveEventualBG = 120.0, sens = 50.0, naiveSens = 45.0)).also {
            it.bg = 150.0
            it.IOB = -0.5
            it.predBGs = Predictions(IOB = listOf(150, 140, 130))
        }
        val naive = tbr().prediction(r, 0L)!!.naive!!
        assertThat(naive.isf).isEqualTo("45")
    }

    @Test
    fun `every line gets an eventual and a lowest marker`() {
        val r = rt(highTemp).also {
            it.predBGs = Predictions(IOB = listOf(150, 140, 130), ZT = listOf(150, 120, 110), COB = listOf(150, 130, 160), UAM = listOf(150, 100, 120))
        }
        val markers = tbr().prediction(r, 0L)!!.markers
        assertThat(markers.map { Triple(it.curve, it.kind, it.value) }).containsExactly(
            Triple(PredictionCurve.IOB, MarkerKind.EVENTUAL, "130"), Triple(PredictionCurve.IOB, MarkerKind.LOWEST, "130"),
            Triple(PredictionCurve.ZT, MarkerKind.EVENTUAL, "110"), Triple(PredictionCurve.ZT, MarkerKind.LOWEST, "110"),
            Triple(PredictionCurve.COB, MarkerKind.EVENTUAL, "160"), Triple(PredictionCurve.COB, MarkerKind.LOWEST, "130"),
            Triple(PredictionCurve.UAM, MarkerKind.EVENTUAL, "120"), Triple(PredictionCurve.UAM, MarkerKind.LOWEST, "100")
        ).inOrder()
        assertThat(markers.first().name).isEqualTo("IOB: eventual")
    }

    @Test
    fun `the lowest after the start time is a cross, and two lines with one point share a marker`() {
        val r = rt(highTemp.copy(predLowFromMinutes = 5, uamLowFromMinutes = 10, minIOBPredBG = 140.0)).also {
            it.predBGs = Predictions(IOB = listOf(150, 140, 130), ZT = listOf(150, 120, 130))
        }
        val chart = tbr().prediction(r, 0L)!!
        val cross = chart.markers.single { it.kind == MarkerKind.LOWEST_AFTER_START }
        // The value the algorithm stored, at its point of the line
        assertThat(listOf(cross.curve, cross.value)).containsExactly(PredictionCurve.IOB, "140").inOrder()
        assertThat(cross.point.x).isEqualTo(0.5f)
        // IOB and ZT both end at 130: one dot in both colours
        val end = chart.markers.single { it.kind == MarkerKind.EVENTUAL }
        assertThat(listOf(end.curve, end.second)).containsExactly(PredictionCurve.IOB, PredictionCurve.ZT).inOrder()
        assertThat(end.name).isEqualTo("IOB/ZT: eventual")
        // Only IOB is long enough for its start line
        assertThat(chart.starts.map { it.label }).containsExactly("IOB ⏱↓")
    }

    @Test
    fun `temp basal numbers in mmol-L`() {
        val s = tbr(GlucoseUnit.MMOL).build(run(rt(highTemp, rate = 2.0, duration = 30)), 1.0, null, null)
        assertThat(s.calc!!.needed!!.lowest).isEqualTo("8.9")
        assertThat(s.calc!!.needed!!.isf).isEqualTo("2.8")
    }

    private val basalGraph = BasalGraphData(
        profileBasal = listOf(GraphDataPoint(-4 * 3_600_000L, 1.0)),
        actualBasal = listOf(GraphDataPoint(-4 * 3_600_000L, 1.0)),
        maxBasal = 2.0
    )

    // COB

    private fun cob() = CobDetailsBuilder(mock(), mock(), mock(), mock(), source(GlucoseUnit.MGDL))

    private fun cobData(time: Long, deviation: Double, absorbed: Double, failOver: Boolean, minImpact: Double = 8.0): AutosensData = mock<AutosensData>().also {
        whenever(it.time).thenReturn(time)
        whenever(it.deviation).thenReturn(deviation)
        whenever(it.usedMinCarbsImpact).thenReturn(minImpact)
        whenever(it.this5MinAbsorption).thenReturn(absorbed)
        whenever(it.failOverToMinAbsorptionRate).thenReturn(failOver)
        whenever(it.sens).thenReturn(50.0)
        whenever(it.activeCarbsList).thenReturn(mutableListOf(AutosensData.CarbsInPast(time = 0L, carbs = 40.0, remaining = 30.0)))
    }

    @Test
    fun `cob without data says so`() {
        val s = cob().build(emptyList(), "0 g", 10.0, 0L)
        assertThat(s.meals).isEmpty()
        assertThat(s.lines.map { it.text }).contains("No data yet")
    }

    @Test
    fun `cob with a meal shows the sum of the last 5 min`() {
        // max(5, 8) × 10 ÷ 50 = 1.6 g per 5 min, × 12 = 19 g/h
        val s = cob().build(listOf(cobData(0L, 10.0, 2.0, false), cobData(300_000L, 5.0, 1.6, true)), "30 g", 10.0, 300_000L)
        assertThat(s.meals.single().text).isEqualTo("30/40 g")
        assertThat(listOf(s.deviation, s.minDeviation, s.isf, s.per5min, s.rate)).containsExactly("5.0", "8.0", "50", "1.6", "19").inOrder()
        assertThat(s.approx).isFalse()
        assertThat(s.notYet).isFalse()
        assertThat(s.chart.points.last().minUsed).isTrue()
        assertThat(s.lines.map { it.text }).contains("Absorption now: 19 g/h")
        // The min carb impact is no top line any more: it is in the popup of "MCI"
        assertThat(s.lines.map { it.text }.filter { it.startsWith("Min carb impact") }).isEmpty()
        assertThat(s.minSum).isNotNull()
    }

    @Test
    fun `carbs left when the cut-off removed a meal are dropped, not absorbed`() {
        val seen = mock<AutosensData>().also { whenever(it.activeCarbsList).thenReturn(mutableListOf(AutosensData.CarbsInPast(time = 0L, carbs = 40.0, remaining = 6.0))) }
        val gone = mock<AutosensData>().also { whenever(it.activeCarbsList).thenReturn(mutableListOf()) }
        val meal = CobDetailsBuilder.Meal(0L, 40.0, 0.0, 0.0)
        assertThat(cob().dropped(listOf(seen, gone), meal)).isEqualTo(6.0)
        // Absorbed before it left the list: nothing dropped
        val empty = mock<AutosensData>().also { whenever(it.activeCarbsList).thenReturn(mutableListOf(AutosensData.CarbsInPast(time = 0L, carbs = 40.0, remaining = 0.1))) }
        assertThat(cob().dropped(listOf(empty, gone), meal)).isEqualTo(0.0)
    }

    @Test
    fun `cob of the loop run is a top line`() {
        val s = cob().build(listOf(cobData(0L, 10.0, 2.0, false), cobData(300_000L, 5.0, 1.6, true)), "30 g", 10.0, 300_000L, loopCob = 29.6)
        assertThat(s.lines.map { it.text }).contains("COB in loop: 29 g")
    }

    @Test
    fun `a meal with 0 g left is absorbed and can be hidden, the rest stays active`() {
        // The active list still holds a meal with 0.2 g left: it shows as "0 / 68 g"
        val list = mutableListOf(
            AutosensData.CarbsInPast(time = 0L, carbs = 68.0, remaining = 0.2),
            AutosensData.CarbsInPast(time = 300_000L, carbs = 15.0, remaining = 15.0)
        )
        val data = listOf(cobData(0L, 10.0, 2.0, false), cobData(300_000L, 5.0, 1.6, true), cobData(600_000L, 5.0, 1.6, true))
        data.forEach { whenever(it.activeCarbsList).thenReturn(list) }
        val s = cob().build(data, "15 g", 10.0, 600_000L)
        assertThat(s.meals.map { it.text }).containsExactly("15/15 g")
        assertThat(s.withAbsorbed!!.meals.map { it.text }).containsExactly("0/68 g", "15/15 g").inOrder()
        // Without the absorbed meal the time axis starts at the active meal
        assertThat(s.chart.mealX).containsExactly(0f)
        // ISF, IC and MCI over the same time for the popup of "Abs & dev": IC = 1.6 × 50 ÷ 8 = 10
        assertThat(s.chart.rates!!.ic).isNotEmpty()
    }

    @Test
    fun `the mci line is on the deviation scale, so a lower column means the mci was used`() {
        // dev 5 < MCI 8: the MCI line is above the column; dev 10 > MCI 8: below it
        val s = cob().build(listOf(cobData(0L, 10.0, 2.0, false), cobData(300_000L, 5.0, 1.6, true)), "30 g", 10.0, 300_000L)
        val (first, last) = s.chart.points
        assertThat(first.minDeviationY!!).isLessThan(first.deviationY)
        assertThat(last.minDeviationY!!).isGreaterThan(last.deviationY)
    }

    @Test
    fun `E9 min carb impact is not shown as 0 when nothing was absorbing`() {
        val s = cob().build(listOf(cobData(0L, 10.0, 0.0, false, minImpact = 0.0), cobData(300_000L, 5.0, 0.0, false, minImpact = 0.0)), "30 g", 10.0, 300_000L)
        assertThat(s.minSum).isNull()
        assertThat(s.chart.points.all { it.minDeviationY == null }).isTrue()
    }

    @Test
    fun `carbs just entered are not shown as absorbed`() {
        val s = cob().build(listOf(cobData(0L, 10.0, 2.0, false), cobData(300_000L, 5.0, 0.0, false)), "30 g", 10.0, 300_000L)
        assertThat(s.notYet).isTrue()
    }

    @Test
    fun `absorption stands on the same 0 as the deviations`() {
        val s = cob().build(listOf(cobData(0L, -3.0, 0.0, false, minImpact = 0.0), cobData(300_000L, 5.0, 1.0, false, minImpact = 0.0)), "30 g", 10.0, 300_000L)
        val first = s.chart.points.first()
        assertThat(first.absorptionY).isEqualTo(s.chart.zeroY)
        assertThat(first.deviationY).isLessThan(s.chart.zeroY)
        assertThat(s.chart.points.last().absorptionY).isGreaterThan(s.chart.zeroY)
        assertThat(s.chart.absorptionTicks.first().label).isEqualTo("0")
    }

    @Test
    fun `slow absorption is the share of points where the minimum was used`() {
        val s = cob().build(listOf(cobData(0L, 10.0, 2.0, false, minImpact = 6.0), cobData(300_000L, 5.0, 1.6, true, minImpact = 8.0)), "30 g", 10.0, 300_000L)
        assertThat(s.chart.points.last().minUsed).isTrue()
        assertThat(s.slowShare!!.text).isEqualTo("50%")
        assertThat(s.slowShare!!.fraction).isEqualTo(0.5f)
    }

    @Test
    fun `the parts of an extended entry make one meal with the part still to come`() {
        val start = 1_000_000L
        val quarter = 15 * 60_000L
        // 60 g over 1 h: 15 g every 15 min. Two parts started, two to come.
        val entry = CA(timestamp = start, duration = 4 * quarter, amount = 60.0)
        val active = listOf(
            AutosensData.CarbsInPast(time = start, carbs = 15.0, remaining = 5.0),
            AutosensData.CarbsInPast(time = start + quarter, carbs = 15.0, remaining = 15.0),
            AutosensData.CarbsInPast(time = start - quarter, carbs = 20.0, remaining = 10.0)
        )
        val future = listOf(CA(timestamp = start + 2 * quarter, duration = 0L, amount = 15.0), CA(timestamp = start + 3 * quarter, duration = 0L, amount = 15.0))
        val meals = cob().meals(active, listOf(entry), future)
        assertThat(meals).hasSize(2)
        // The normal entry is first (older) and has nothing to come
        assertThat(meals[0].future).isEqualTo(0.0)
        assertThat(listOf(meals[1].carbs, meals[1].remaining, meals[1].future)).containsExactly(30.0, 20.0, 30.0).inOrder()
    }

    @Test
    fun `the wizard's normal and extended entries make one meal`() {
        val start = 1_000_000L
        val hour = 60 * 60_000L
        // The wizard saves 50 g now and 12 g over 2 h starting 1 h later, both at the same moment
        val normal = CA(timestamp = start, duration = 0L, amount = 50.0, dateCreated = start)
        val extended = CA(timestamp = start + hour, duration = 2 * hour, amount = 12.0, dateCreated = start + 1_000L)
        val active = listOf(
            AutosensData.CarbsInPast(time = start, carbs = 50.0, remaining = 30.0),
            AutosensData.CarbsInPast(time = start + hour, carbs = 6.0, remaining = 6.0)
        )
        val future = listOf(CA(timestamp = start + 2 * hour, duration = 0L, amount = 6.0))
        val meal = cob().meals(active, listOf(normal, extended), future).single()
        assertThat(listOf(meal.carbs, meal.remaining, meal.future)).containsExactly(56.0, 36.0, 6.0).inOrder()
        assertThat(meal.time).isEqualTo(start)
        // Its eCarbs entry starts 1 h after the meal: it is part of the meal, not an absorbed meal of its own
        assertThat(cob().absorbedMeals(listOf(meal), listOf(normal, extended), start + 2 * hour)).isEmpty()
    }

    @Test
    fun `absorption per hour is the average and marks the min impact part`() {
        // deviation 4 below min 8: absorbed 1.6 g is all min impact; deviation 16 above: absorbed 3.2 g, min part 1.6 g
        val hours = cob().hours(listOf(cobData(300_000L, 4.0, 1.6, true), cobData(600_000L, 16.0, 3.2, false)))
        val hour = hours.single()
        assertThat(hour.bar.text).isEqualTo("29 g/h")
        // Two 5-min values: a part hour with its start and its minutes (the test clock always says 14:05)
        assertThat(hour.label).isEqualTo("14:05 (10m)")
        // average (1.6 + 3.2) ÷ 2 × 12 = 28.8 g/h; min part 1.6 g each 5 min = 19.2 g/h
        assertThat(hour.minFraction!!).isWithin(1e-4f).of(19.2f / 28.8f)
    }

    @Test
    fun `absorption per hour follows the clock`() {
        // 23:55–00:00 is the hour before; 00:00–00:05 starts the next one
        val hours = cob().hours(listOf(cobData(0L, 10.0, 1.0, false), cobData(300_000L, 10.0, 1.0, false)))
        assertThat(hours).hasSize(2)
    }

    @Test
    fun `fully absorbed meals of the last hours are offered`() {
        val now = 10 * 3_600_000L
        val active = listOf(CobDetailsBuilder.Meal(now - 3_600_000L, 20.0, 10.0, 0.0))
        val entries = listOf(
            CA(timestamp = now - 3_600_000L, duration = 0L, amount = 20.0),
            CA(timestamp = now - 4 * 3_600_000L, duration = 0L, amount = 30.0),
            CA(timestamp = now - 8 * 3_600_000L, duration = 0L, amount = 40.0)
        )
        val absorbed = cob().absorbedMeals(active, entries, now)
        // The active one is not repeated, the one of 8 h ago is too old
        assertThat(absorbed.map { it.carbs }).containsExactly(30.0)
        assertThat(absorbed.single().remaining).isEqualTo(0.0)
    }

    @Test
    fun `old data shows its time instead of now`() {
        val s = cob().build(listOf(cobData(0L, 10.0, 2.0, false), cobData(300_000L, 5.0, 1.6, true)), "30 g", 10.0, 300_000L + 20 * 60_000L)
        assertThat(s.lines.map { it.text }).contains("Absorption at 14:05: 19 g/h")
    }

    @Test
    fun `cob isf without an average is the profile isf`() {
        val s = cob().build(listOf(cobData(0L, 10.0, 2.0, false), cobData(300_000L, 5.0, 1.6, true)), "30 g", 10.0, 300_000L, isfIsAverage = false)
        assertThat(s.isfIsAverage).isFalse()
    }

    // SMB

    private fun smb() = SmbDetailsBuilder(mock(), tbr(), source(GlucoseUnit.MGDL))

    private val smbRan = highTemp.copy(
        tempBasalPath = TempBasalPath.SMB_LOW_TEMP, smbEnabled = true, smbBlockedByGuard = null, maxIob = 3.0,
        maxBolus = 0.3, smbMinutes = 30, smbUamMinutes = false, microBolusUnrounded = 0.3, bolusIncrement = 0.05, microBolus = 0.3,
        smbIntervalMinutes = 3, smbTooSoon = false
    )

    private fun smbRt(d: RtDetails, units: Double? = 0.3) = rt(d, rate = 0.0, duration = 30, units = units).also { it.insulinReq = 0.86; it.IOB = 0.92 }

    @Test
    fun `smb given shows the chain from needed to the smb`() {
        val p: OapsProfile = mock()
        whenever(p.current_basal).thenReturn(0.6)
        val s = smb().build(run(smbRt(smbRan), smbGiven = 0.3, profile = p), emptyList(), 0L)
        // No top lines: the time is in the loop timer, the SMB given in the state box
        assertThat(s.lines).isEmpty()
        assertThat(s.timer).isNotNull()
        assertThat(s.state!!.title).contains("0.30 U")
        assertThat(s.state!!.tone).isEqualTo(StateTone.GOOD)
        val c = s.chain!!
        // 0.86 ÷ 2 = 0.43; min(0.43, 0.30) = 0.30 → 6 steps of 0.05 = 0.30
        assertThat(listOf(c.needed, c.half, c.maxSmb, c.limited, c.steps, c.step, c.smb)).containsExactly("0.86", "0.43", "0.30", "0.30", "6", "0.05", "0.30").inOrder()
        assertThat(c.cut).isTrue()
        assertThat(c.approx).isFalse()
        assertThat(listOf(c.minutes, c.currentBasal)).containsExactly("30", "0.60").inOrder()
        assertThat(c.uamMinutes).isFalse()
        assertThat(c.given).isTrue()
        assertThat(listOf(s.decisionAt, s.decisionTone)).containsExactly(SmbDecisionAt.END, DecisionTone.GO).inOrder()
        assertThat(s.tempLine).isEqualTo("With this SMB: temp basal 0.00 U/h · 30 min")
        assertThat(s.iobRoom!!.room).isEqualTo("room 2.08 U")
        assertThat(s.reason).isEmpty()
    }

    @Test
    fun `M3 max iob is not cut when a negative iob gives the room`() {
        // IOB −0.6, max IOB 3.0, needed 3.2: 3.2 is not above 3.0 − (−0.6) = 3.6
        val d = smbRan.copy(insulinReqUncapped = 3.2, maxIobLimited = false)
        val room = smb().build(run(smbRt(d).also { it.IOB = -0.6; it.insulinReq = 3.2 }), emptyList(), 0L).iobRoom!!
        assertThat(room.cut).isFalse()
        assertThat(room.roomEnd).isGreaterThan(room.maxIob)
        assertThat(room.negativeRoom).isEqualTo("IOB below 0: 0.60 U more room")
    }

    @Test
    fun `M4 the COB value of Pred low is not called the highest COB value`() {
        assertThat(source(GlucoseUnit.MGDL).rh.gs(UiStrings.chip_details_cob_max)).isEqualTo("COB above IOB")
    }

    @Test
    fun `E5 no pump steps when the needed is below 0`() {
        val d = smbRan.copy(insulinReqUncapped = -0.6, microBolusUnrounded = -0.3, microBolus = -0.3, bolusIncrement = 0.1)
        val c = smb().build(run(smbRt(d, units = null).also { it.insulinReq = -0.6 }), emptyList(), 0L).chain!!
        assertThat(c.negative).isTrue()
        assertThat(c.steps).isEmpty()
        val s = smb().build(run(smbRt(d, units = null).also { it.insulinReq = -0.6 }), emptyList(), 0L)
        // The line goes after the SMB sum and carries the box title
        assertThat(s.decisionAt).isEqualTo(SmbDecisionAt.SMB)
        assertThat(s.decision).isEqualTo(s.state!!.title)
    }

    @Test
    fun `an smb asked for but not given is not shown as given`() {
        val s = smb().build(run(smbRt(smbRan), smbGiven = null), emptyList(), 0L)
        assertThat(s.tempLine).isEmpty()
        assertThat(s.state!!.title).isEqualTo("SMB allowed")
        // Allowed but not given is not green: it is not a dose
        assertThat(s.state!!.tone).isEqualTo(StateTone.NEUTRAL)
    }

    @Test
    fun `guard below the low limit blocks smb`() {
        val d = RtDetails(smbEnabled = true, smbBlockedByGuard = true, minGuardBG = 60.0, threshold = 70.0, maxIob = 3.0)
        val s = smb().build(run(smbRt(d, units = null)), emptyList(), 0L)
        // The line goes right after the guard bar
        assertThat(listOf(s.decisionAt, s.decision)).containsExactly(SmbDecisionAt.GUARD, "SMB blocked").inOrder()
        assertThat(s.chain).isNull()
        assertThat(listOf(s.state!!.title, s.state!!.reason)).containsExactly("SMB blocked", "The guard is below the low limit.").inOrder()
        assertThat(s.state!!.tone).isEqualTo(StateTone.BAD)
    }

    @Test
    fun `a blocked smb still shows the insulin needed, without the smb steps`() {
        val s = smb().build(run(smbRt(smbRan.copy(smbBlockedByGuard = true, maxBolus = null), units = null)), emptyList(), 0L)
        val c = s.chain!!
        assertThat(c.given).isFalse()
        assertThat(c.needed).isEqualTo("1.20")
        // Max SMB is not known: the half, but no SMB that the loop could not give
        assertThat(listOf(c.half, c.limited, c.smb)).containsExactly("0.60", "", "").inOrder()
        assertThat(s.decisionAt).isEqualTo(SmbDecisionAt.GUARD)
    }

    @Test
    fun `smb not reached when eventual BG is below min BG`() {
        val d = RtDetails(smbEnabled = true, lowTempInsulinReq = -0.4, lowTempSens = 50.0)
        val s = smb().build(run(smbRt(d, units = null)), emptyList(), 0L)
        assertThat(listOf(s.state!!.title, s.state!!.reason)).containsExactly("SMB skipped", "Eventual BG is below min BG: no insulin is needed.").inOrder()
        // The needed of the low path, below 0
        assertThat(s.chain!!.negative).isTrue()
        assertThat(s.needed!!.lowPath).isTrue()
        // The run stopped at the guard part, not after the BG change
        assertThat(s.decisionAt).isEqualTo(SmbDecisionAt.GUARD)
    }

    @Test
    fun `max IOB is blocked when IOB is at max IOB, and cut when it lowers the insulin needed`() {
        val atMax = smb().build(run(smbRt(smbRan).also { it.IOB = 3.0 }), emptyList(), 0L).iobRoom!!
        assertThat(atMax.blocked).isTrue()
        val cut = smb().build(run(smbRt(smbRan.copy(maxIobLimited = true, insulinReqUncapped = 3.0))), emptyList(), 0L).iobRoom!!
        assertThat(listOf(cut.blocked, cut.cut)).containsExactly(false, true).inOrder()
    }

    @Test
    fun `smb off and too soon are named`() {
        val off = smb().build(run(smbRt(RtDetails(smbEnabled = false), units = null)), emptyList(), 0L)
        assertThat(listOf(off.state!!.title, off.state!!.reason)).containsExactly("SMB off", "SMB is off for this run (settings or conditions).").inOrder()
        assertThat(off.wait.relevant).isFalse()
        assertThat(smb().build(run(smbRt(smbRan.copy(smbTooSoon = true), units = null)), emptyList(), 0L).state!!.reason).isEqualTo("Too soon after the last bolus (SMB interval 3 min).")
    }

    @Test
    fun `smb without a loop run says so, the timeline comes from the database`() {
        val s = smb().build(null, listOf(-600_000L to 0.2, -60_000L to 0.3), 0L)
        assertThat(s.lines.map { it.text }).containsExactly("No data yet")
        // One thin column per SMB
        assertThat(s.timeline!!.points.count { it.y > 0f }).isEqualTo(2)
        assertThat(s.timeline!!.empty).isFalse()
        // No SMB in the last hour: the chart is still there, empty
        assertThat(smb().build(null, emptyList(), 0L).timeline!!.empty).isTrue()
    }

    // IOB

    @Test
    fun `iob curve splits bolus and basal`() {
        val b = IobDetailsBuilder(mock(), mock(), source(GlucoseUnit.MGDL))
        val curve = b.curve(listOf(IobTotal(0L).also { it.iob = 1.0; it.basaliob = -0.2 }, IobTotal(300_000L).also { it.iob = 0.5; it.basaliob = 0.0 }))!!
        assertThat(curve.points).hasSize(2)
        // Negative basal IOB goes below 0, the total is under the bolus part
        assertThat(curve.zeroY).isGreaterThan(0f)
        assertThat(curve.points.first().negativeBasalY).isLessThan(curve.zeroY)
        assertThat(curve.points.first().bolusY).isGreaterThan(curve.points.first().totalY)
        assertThat(curve.points.last().negativeBasalY).isEqualTo(curve.zeroY)
    }

    @Test
    fun `iob now bars add up for positive and negative basal`() {
        val b = IobDetailsBuilder(mock(), mock(), source(GlucoseUnit.MGDL))
        // (bolus, basal): the five cases of the phone feedback
        listOf(1.0 to -1.0, 5.0 to -1.0, 3.0 to 3.0, 0.5 to -1.5, 0.0 to -1.0).forEach { (bolus, basal) ->
            val bar = b.nowBar(bolus, basal)
            // The basal bar starts at 0: a negative basal IOB is left of 0
            assertThat(bar.zero).isIn(com.google.common.collect.Range.closed(0f, 1f))
            if (basal < 0) assertThat(bar.basalEnd).isLessThan(bar.zero) else assertThat(bar.basalEnd).isGreaterThan(bar.zero)
            if (bolus + basal < 0) assertThat(bar.total).isLessThan(bar.zero)
            if (bolus + basal == 0.0) assertThat(bar.total).isEqualTo(bar.zero)
        }
    }

    @Test
    fun `guard line joins min BG and eventual BG, and the delta rows check their limits`() {
        val d = RtDetails(
            minGuardBG = 90.0, threshold = 70.0, guardUsesCob = false, guardUsesUam = false, minIOBGuardBG = 90.0, thresholdMinBg = 100.0,
            maxDelta = 30.0, minDelta = -2.0, expectedDelta = 1.0
        )
        val r = rt(d)
        // Eventual 180 is far above 70..100: at the end of the line, after a break mark
        val far = tbr().guardBar(r, d)!!
        assertThat(far.eventualOff).isTrue()
        assertThat(far.eventualOk).isTrue()
        r.eventualBG = 95.0
        val low = tbr().guardBar(r, d)!!
        assertThat(low.eventualOff).isFalse()
        assertThat(low.eventualOk).isFalse()
        assertThat(low.eventualFraction!!).isLessThan(low.minBgFraction!!)
        // SMB dialog: max delta 30 > 20 % of BG 120 = 24 switches SMB off: a cross before the title; no min delta row
        val smbDelta = tbr().deltaCheck(r, d, tempBasal = false)!!
        assertThat(smbDelta.maxDelta!!.bad).isTrue()
        assertThat(smbDelta.maxDelta!!.valueFraction).isGreaterThan(smbDelta.maxDelta!!.limitFraction)
        assertThat(smbDelta.passed).isFalse()
        assertThat(smbDelta.minDelta).isNull()
        // Temp basal dialog: min delta −2 < expected 1, no max delta row; the check fails only when min delta kept the basal
        val tbrDelta = tbr().deltaCheck(r, d, tempBasal = true)!!
        assertThat(tbrDelta.maxDelta).isNull()
        assertThat(tbrDelta.minDelta!!.bad).isTrue()
        assertThat(tbrDelta.passed).isTrue()
        assertThat(tbr().deltaCheck(r, d.copy(basalDeltaBelowExpected = true), tempBasal = true)!!.passed).isFalse()
    }

    @Test
    fun `the delta popup puts the deltas, BG and its 20 percent on one scale`() {
        val d = RtDetails(maxDelta = 9.0, delta = 9.0, shortAvgDelta = 4.0, longAvgDelta = -2.0, minDelta = 4.0, expectedDelta = 1.0)
        val popup = tbr().deltaCheck(rt(d), d, tempBasal = false)!!.maxDelta!!.popup!!
        // max( 9 , 4 , −2 ) = 9, limit 20 % × BG 120 = 24
        assertThat(popup.pick.used).isEqualTo(0)
        assertThat(popup.limit).isEqualTo("24.0")
        assertThat(listOf(popup.share, popup.bg)).containsExactly("20%", "120").inOrder()
        assertThat(popup.shareApprox).isFalse()
        // Zoomed: −2 less a margin of 10 % (3.2) to 24 × 1.25, BG past the end; full range: BG on the bar
        assertThat(popup.zoom.limit).isWithin(1e-3f).of(29.2f / 35.2f)
        assertThat(popup.zoom.bg!!).isGreaterThan(1f)
        assertThat(popup.full!!.bg!!).isLessThan(1f)
        // The deltas on their own scale: a bit of room after the max delta, a negative delta left of the zero line
        assertThat(popup.pick.scale.result).isLessThan(1f)
        assertThat(popup.pick.scale.terms[2]).isLessThan(popup.pick.scale.zero)
        val min = tbr().deltaCheck(rt(d), d, tempBasal = true)!!.minDelta!!.popup!!
        assertThat(min.pick.max).isFalse()
        assertThat(min.full).isNull()
        assertThat(min.pick.used).isEqualTo(1)
        // Without a stored dev there is no dev sum
        assertThat(min.eventual).isNull()
    }

    @Test
    fun `the route is the first one the code takes and says why min delta counts`() {
        val b = tbr()
        val zero = RtDetails(lowGuardZeroTemp = true, minGuardBG = 60.0, threshold = 70.0, thresholdMinBg = 100.0, smbEnabled = true)
        val zeroRoute = b.route(rt(zero), zero)!!
        assertThat(zeroRoute.route).isEqualTo(TbrRoute.ZERO_TEMP)
        assertThat(b.minDeltaUse(zeroRoute, zero).first).isFalse()
        val below = RtDetails(thresholdMinBg = 100.0, smbEnabled = true)
        val r = rt(below).also { it.eventualBG = 90.0 }
        val belowRoute = b.route(r, below)!!
        assertThat(belowRoute.route).isEqualTo(TbrRoute.BELOW_TARGET)
        assertThat(b.minDeltaUse(belowRoute, below).first).isTrue()
        // Above target: min delta counts only with SMB off
        val above = RtDetails(thresholdMinBg = 100.0, smbEnabled = true, maxBolus = 1.0)
        val aboveRoute = b.route(rt(above), above)!!
        assertThat(aboveRoute.withSmb).isTrue()
        assertThat(b.minDeltaUse(aboveRoute, above).first).isFalse()
        assertThat(b.minDeltaUse(aboveRoute, above.copy(smbEnabled = false)).first).isTrue()
        // smbEnabled is stored before max delta and the guard switch SMB off: then SMB is off and min delta counts
        val blocked = above.copy(smbBlockedByMaxDelta = true)
        assertThat(b.route(rt(blocked), blocked)!!.withSmb).isFalse()
        assertThat(b.minDeltaUse(aboveRoute, blocked).first).isTrue()
        assertThat(b.minDeltaUse(aboveRoute, above.copy(smbBlockedByGuard = true)).first).isTrue()
        // IOB above max IOB ends the run before the SMB part (no max bolus), but SMB was on
        val noBolus = above.copy(maxBolus = null)
        assertThat(b.route(rt(noBolus), noBolus)!!.withSmb).isTrue()
    }

    @Test
    fun `the temp basal delta row says whether SMB is on and why not`() {
        val b = tbr()
        val d = RtDetails(minDelta = 1.0, expectedDelta = 0.5, smbEnabled = true, microBolusAllowed = true)
        fun line(x: RtDetails) = b.deltaCheck(rt(x), x, tempBasal = true)!!.smbLine
        assertThat(line(d)).isEqualTo("SMB on")
        assertThat(line(d.copy(smbBlockedByGuard = true))).isEqualTo("SMB off: guard below low")
        assertThat(line(d.copy(smbBlockedByMaxDelta = true))).isEqualTo("SMB off: max Δ above 20% of BG")
        assertThat(line(d.copy(smbEnabled = false))).isEqualTo("SMB off: no SMB rule on")
        assertThat(line(d.copy(smbEnabled = false, microBolusAllowed = false))).isEqualTo("SMB off: not allowed")
        // The SMB dialog has no SMB line
        assertThat(b.deltaCheck(rt(d.copy(maxDelta = 1.0)), d.copy(maxDelta = 1.0), tempBasal = false)!!.smbLine).isEmpty()
    }

    @Test
    fun `the guard check fails when BG or the guard is below the low limit`() {
        val d = RtDetails(minGuardBG = 90.0, threshold = 70.0, guardUsesCob = false, guardUsesUam = false, minIOBGuardBG = 90.0)
        val r = rt(d)
        assertThat(tbr().guardBar(r, d)!!.passed).isTrue()
        r.bg = 65.0
        assertThat(tbr().guardBar(r, d)!!.passed).isFalse()
        assertThat(tbr().guardBar(rt(d.copy(minGuardBG = 60.0)), d.copy(minGuardBG = 60.0))!!.passed).isFalse()
    }

    @Test
    fun `ZT UAM low is made in the case the run took`() {
        val b = tbr()
        // Low 70, target 100 (the run's target)
        val base = RtDetails(minUAMPredBG = 140.0, threshold = 70.0)
        fun calc(zt: Double, stored: Double) = b.ztUamCalc(rt(base.copy(minZTGuardBG = zt)), base.copy(minZTGuardBG = zt), stored)!!
        // ZT ↓ 60 < low: ( 140 + 60 ) ÷ 2 = 100
        calc(60.0, 100.0).let {
            assertThat(it.case).isEqualTo(ZtUamCase.BELOW_LOW)
            assertThat(it.approx).isFalse()
        }
        // ZT ↓ 82: pct = 12 ÷ 30 = 40 %, blended = 140 × 40 % + 82 × 60 % = 105.2, ( 140 + 105.2 ) ÷ 2 = 122.6 → 123
        calc(82.0, 123.0).let {
            assertThat(it.case).isEqualTo(ZtUamCase.BLEND)
            assertThat(listOf(it.pct, it.rest, it.blended)).containsExactly("40%", "60%", "105").inOrder()
            assertThat(it.approx).isFalse()
        }
        // ZT ↓ 150 ≥ target and above UAM ↓ 140: ( 140 + 150 ) ÷ 2 = 145
        assertThat(calc(150.0, 145.0).case).isEqualTo(ZtUamCase.ABOVE_UAM)
        // ZT ↓ 120 ≥ target, below UAM ↓: UAM ↓ alone
        assertThat(calc(120.0, 140.0).case).isEqualTo(ZtUamCase.UAM)
        // A stored value these numbers do not give: about
        assertThat(calc(120.0, 138.0).approx).isTrue()
    }

    @Test
    fun `the zero temp bars show the asked minutes and the steps of 30 on 120 min`() {
        // 0.85 U at 0.60 U/h = 85 min asked; the pump gets 90 min
        val bars = tbr().zeroBars(0.85, 0.6, 90)!!
        assertThat(bars.askedMinutes).isEqualTo(85)
        assertThat(bars.axisMinutes).isEqualTo(120)
        assertThat(bars.pumpFraction).isEqualTo(0.75f)
        assertThat(bars.pumpRateFraction).isEqualTo(0f)
        assertThat(tbr().zeroBars(0.85, null, 90)).isNull()
    }

    @Test
    fun `guard bar blends COB and UAM and does not show ZT`() {
        val d = RtDetails(
            minGuardBG = 115.0, threshold = 63.0, guardUsesCob = true, guardUsesUam = true, guardCarbsFraction = 0.43,
            minCOBGuardBG = 120.0, minUAMGuardBG = 110.0, minZTGuardBG = 50.0, minIOBGuardBG = 100.0
        )
        val bar = tbr().guardBar(smbRt(d, units = null), d)!!
        assertThat(bar.points.map { it.curve }).containsExactly(PredictionCurve.UAM, PredictionCurve.COB).inOrder()
        // The guard block in the colours of its lines, COB first
        assertThat(bar.guardFrom).containsExactly(PredictionCurve.COB, PredictionCurve.UAM).inOrder()
        assertThat(bar.shares.map { it.curve to it.text }).containsExactly(PredictionCurve.COB to "43% of carbs left", PredictionCurve.UAM to "UAM 57%").inOrder()
        assertThat(bar.allowed).isTrue()
        assertThat(bar.lowFraction).isLessThan(bar.guardFraction)
        val mix = tbr().mix(smbRt(d, units = null), d)!!
        assertThat(mix.parts).containsExactly(PredictionCurve.COB to "120", PredictionCurve.UAM to "110").inOrder()
        assertThat(listOf(mix.carbsShare, mix.restShare, mix.guard)).containsExactly("43%", "57%", "115").inOrder()
        assertThat(mix.ztNote).isTrue()
    }

    @Test
    fun `guard shares are always shown, also for one line alone`() {
        val uam = RtDetails(minGuardBG = 110.0, threshold = 63.0, guardUsesCob = false, guardUsesUam = true, minUAMGuardBG = 110.0)
        assertThat(tbr().guardBar(smbRt(uam), uam)!!.shares.map { it.curve to it.fraction }).containsExactly(PredictionCurve.UAM to 1f)
        val iob = RtDetails(minGuardBG = 100.0, threshold = 63.0, guardUsesCob = false, guardUsesUam = false, minIOBGuardBG = 100.0)
        assertThat(tbr().guardBar(smbRt(iob), iob)!!.shares.map { it.curve to it.text }).containsExactly(PredictionCurve.IOB to "IOB 100%")
    }

    @Test
    fun `eventual BG comes from the line end that set it, else from naive plus dev`() {
        val d = RtDetails(naiveEventualBG = 150.0, minDelta = 2.0)
        // eventual BG of the run is 180: the end of the COB line
        val byCob = smbRt(d).also { it.predBGs = Predictions(IOB = listOf(150, 140), COB = listOf(150, 180), UAM = listOf(150, 170)) }
        assertThat(tbr().eventualFrom(byCob)).isEqualTo(PredictionCurve.COB)
        val cobSum = tbr().eventualSum(byCob, d)!!
        assertThat(cobSum.dev).isEmpty()
        assertThat(listOf(cobSum.cob, cobSum.uam, cobSum.eventual)).containsExactly("180", "170", "180").inOrder()
        // No line ends at 180: naive + dev; the UAM end above eventual BG was not used, so it is not in the sum
        val byNaive = smbRt(d).also { it.predBGs = Predictions(IOB = listOf(150, 140), UAM = listOf(150, 200)) }
        assertThat(tbr().eventualFrom(byNaive)).isNull()
        val naiveSum = tbr().eventualSum(byNaive, d)!!
        assertThat(naiveSum.dev).isNotEmpty()
        assertThat(naiveSum.uam).isNull()
        assertThat(naiveSum.bgi).isNotEmpty()
        // As bars: naive 150 then dev up to naive + dev 180, the line at eventual BG; no bars without dev
        assertThat(naiveSum.naiveDev).isEqualTo("180")
        val bars = naiveSum.bars!!
        assertThat(bars.naiveDev).isGreaterThan(bars.naive)
        assertThat(bars.eventual).isEqualTo(bars.naiveDev)
        assertThat(bars.uam).isNull()
        assertThat(cobSum.bars).isNull()
    }

    @Test
    fun `an SMB below one pump step says so in the state box`() {
        val tiny = smbRan.copy(microBolusUnrounded = 0.04, microBolus = 0.0)
        val s = smb().build(run(smbRt(tiny, units = null).also { it.insulinReq = 0.08 }), emptyList(), 0L)
        assertThat(s.state!!.title).contains("0.04")
        assertThat(s.state!!.reason).contains("0.05")
    }

    /** Each step of a target line goes right (flat) or straight up or down (a change): never a slope, never back in time. */
    private fun assertSteps(line: List<ChartPoint>) {
        line.zipWithNext().forEach { (a, b) ->
            // Never the same x twice: the chart keeps one point per x, and the step would become a diagonal
            assertThat(b.x).isGreaterThan(a.x)
            // Flat, or a step: a change within a few seconds of 24 h
            assertThat(a.y == b.y || b.x - a.x < 1e-4f).isTrue()
        }
    }

    @Test
    fun `target lines stay one line with steps in every case`() {
        val hour = 3_600_000L
        val min = 60_000L
        fun result(t: Long, target: Double) = mock<APSResult>().also {
            whenever(it.date).thenReturn(t)
            whenever(it.targetBG).thenReturn(target)
        }
        val b = target(GlucoseUnit.MGDL)
        val now = 24 * hour
        val cases = listOf(
            // A gap of 2 h without loop runs
            listOf(result(hour, 100.0), result(3 * hour, 100.0), result(3 * hour + 5 * min, 100.0)) to emptyList(),
            // A temp target in the middle, with a gap inside it
            listOf(result(hour, 100.0), result(5 * hour, 140.0), result(5 * hour + 5 * min, 140.0), result(5 * hour + 40 * min, 140.0), result(7 * hour, 100.0)) to
                listOf(TT(timestamp = 5 * hour - min, reason = TT.Reason.ACTIVITY, highTarget = 140.0, lowTarget = 140.0, duration = hour)),
            // A temp target that started before the window and one that runs now
            listOf(result(0L, 80.0), result(30 * min, 80.0), result(2 * hour, 100.0), result(23 * hour, 72.0), result(now - 5 * min, 72.0)) to
                listOf(
                    TT(timestamp = -hour, reason = TT.Reason.EATING_SOON, highTarget = 80.0, lowTarget = 80.0, duration = 2 * hour),
                    TT(timestamp = 23 * hour - min, reason = TT.Reason.HYPOGLYCEMIA, highTarget = 72.0, lowTarget = 72.0, duration = 2 * hour)
                ),
            // Two temp targets right after each other, and the autosens target moving every run
            listOf(result(hour, 100.0), result(hour + 5 * min, 98.0), result(hour + 10 * min, 96.0), result(4 * hour, 120.0), result(5 * hour, 130.0), result(6 * hour, 97.0)) to
                listOf(
                    TT(timestamp = 4 * hour - min, reason = TT.Reason.ACTIVITY, highTarget = 120.0, lowTarget = 120.0, duration = hour),
                    TT(timestamp = 5 * hour - min, reason = TT.Reason.CUSTOM, highTarget = 130.0, lowTarget = 130.0, duration = hour)
                )
        )
        cases.forEach { (results, tempTargets) ->
            val h = b.history(results, now, tempTargets)!!
            assertThat(h.algorithm).hasSize(1)
            assertSteps(h.algorithm.single())
            // One line per temp target, on top of the algorithm line
            assertThat(h.tempTargets.map { it.reason }).containsExactlyElementsIn(tempTargets.map { it.reason })
            h.tempTargets.forEach { part ->
                assertSteps(part.points)
                part.points.forEach { p -> assertThat(h.algorithm.single().any { it.y == p.y }).isTrue() }
            }
        }
        // The colour covers the whole temp target, from its start to its end, also before its first loop run
        val part = b.history(cases[1].first, now, cases[1].second)!!.tempTargets.single().points
        assertThat(part.first().x).isWithin(1e-6f).of((5 * hour - min).toFloat() / now)
        assertThat(part.last().x).isWithin(1e-6f).of((6 * hour - min).toFloat() / now)
        // Only a temp target that runs now gives the dot of now
        assertThat(b.history(cases[2].first, now, cases[2].second)!!.currentReason).isEqualTo(TT.Reason.HYPOGLYCEMIA)
        assertThat(b.history(cases[1].first, now, cases[1].second)!!.currentReason).isNull()
    }

    @Test
    fun `low limit is halfway from min BG to 40 and the LGS setting when higher`() {
        val low = tbr().lowSource(RtDetails(threshold = 75.0, thresholdMinBg = 100.0, lgsThreshold = 75.0))!!
        assertThat(listOf(low.minBg, low.floor, low.fromMinBg, low.lgs, low.result)).containsExactly("100", "40", "70", "75", "75").inOrder()
        // The max() as bars: LGS is the result, above the value from min BG
        assertThat(low.lgsFraction).isGreaterThan(low.fromMinBgFraction)
        assertThat(low.resultFraction).isEqualTo(low.lgsFraction)
    }

    @Test
    fun `the max delta scales always show a part below and above zero`() {
        listOf(listOf(-5.0, -3.0, -2.0), listOf(5.0, 3.0, 2.0)).forEach { (last, short, long) ->
            val d = RtDetails(maxDelta = maxOf(last, short, long), delta = last, shortAvgDelta = short, longAvgDelta = long)
            val popup = tbr().deltaCheck(rt(d), d, tempBasal = false)!!.maxDelta!!.popup!!
            listOf(popup.pick.scale, popup.zoom, popup.full!!).forEach {
                assertThat(it.zero).isGreaterThan(0.02f)
                assertThat(it.zero).isLessThan(0.98f)
            }
        }
    }

    @Test
    fun `the delta factor has the bars of min delta against the expected delta`() {
        // BG falls by 1, expected 4: factor 0.25
        val d = RtDetails(lowTempInsulinReq = -0.1, lowTempSens = 50.0, lowTempDeltaFactor = 0.25, sens = 50.0, delta = -1.0, shortAvgDelta = 0.0, minDelta = -1.0, expectedDelta = -4.0, thresholdMinBg = 100.0)
        val needed = tbr().needed(rt(d).also { it.eventualBG = 90.0 })!!
        assertThat(needed.deltaFactorSum!!.factor).isEqualTo("0.25")
        val bars = needed.deltaFactorBars!!
        assertThat(bars.bad).isFalse()
        // Both below 0, the expected delta further down
        assertThat(bars.zoom.limit).isLessThan(bars.zoom.result)
        assertThat(bars.zoom.result).isLessThan(bars.zoom.zero)
    }

    @Test
    fun `dev shows each delta the run tried, the kept one last`() {
        // min( 1 , 2 ) − BGI 2 gives a dev below 0, min( 2 , 4 ) too, so the long average alone
        val d = RtDetails(naiveEventualBG = 150.0, delta = 1.0, shortAvgDelta = 2.0, longAvgDelta = 4.0, bgi = 2.5, deviation = 9.0, deviationDeltaFrom = 2, deviationDelta = 4.0)
        val c = tbr().eventualSum(smbRt(d), d)!!.cases!!
        assertThat(c.cases.map { it.from to it.used }).containsExactly(0 to false, 1 to false, 2 to true).inOrder()
        assertThat(c.cases.map { it.dev }).containsExactly("-9.0", "-3.0", "9.0").inOrder()
        assertThat(c.usedKinds).containsExactly(DeltaKind.LONG_AVG)
        assertThat(c.loser).isNull()
        // The first delta used: min( Δ last , Δ short avg ), the short average is not taken
        val first = d.copy(delta = 4.0, shortAvgDelta = 3.0, deviation = 3.0, deviationDeltaFrom = 0, deviationDelta = 3.0)
        val c0 = tbr().eventualSum(smbRt(first), first)!!.cases!!
        assertThat(c0.cases).hasSize(1)
        assertThat(c0.loser).isEqualTo(DeltaKind.LAST)
    }

    @Test
    fun `too soon after the last bolus draws the wait to the SMB time`() {
        val last = 1_000_000L
        val d = smbRan.copy(smbTooSoon = true, lastBolusTime = last)
        val s = smb().build(run(smbRt(d, units = null)).copy(time = last + 60_000), emptyList(), last + 60_000)
        val wait = s.wait
        assertThat(wait.relevant).isTrue()
        // 3 min interval less the 6 s tolerance: 60 s of 174 s
        assertThat(wait.elapsed.toDouble()).isWithin(0.01).of(60.0 / 174.0)
    }

    @Test
    fun `low glucose suspend shows how long the zero temp lasts`() {
        val d = RtDetails(algorithmBasal = 1.0, minGuardBG = 60.0, threshold = 70.0, sens = 50.0, lowGuardZeroTemp = true, worstCaseInsulinReq = 0.8, zeroTempMinutes = 60)
        val s = tbr().build(run(rt(d, rate = 0.0, duration = 60)), 1.0, null, null)
        assertThat(listOf(s.calc!!.situation, s.decisionAt, s.decisionTone)).containsExactly(TbrSituation.LOW_GUARD, TbrDecisionAt.GUARD, DecisionTone.STOP).inOrder()
        val low = s.calc!!.lowGuard!!
        assertThat(listOf(low.value, low.low, low.target, low.isf, low.worstCase)).containsExactly("60", "70", "100", "50", "0.80").inOrder()
        // 60 × 0.80 ÷ 1.00 = 48, in steps of 30 = 60, between 30 and 120 = 60
        val m = s.calc!!.minutes!!
        assertThat(listOf(m.insulin, m.basal, m.rounded)).containsExactly("0.80", "1.00", false).inOrder()
        assertThat(m.info).isEqualTo("The zero temp is set in steps of 30 min: at least 30 min, at most 120 min.")
        assertThat(listOf(m.whole, m.stepped, m.lo, m.hi, m.final)).containsExactly(48, 60, 30, 120, 60).inOrder()
        assertThat(m.approx).isFalse()
        assertThat(s.reason).isEmpty()
    }

    @Test
    fun `in range is not shown with SMB on, IOB is a bar against max IOB`() {
        val rt = rt(RtDetails(), rate = 0.0, duration = 30).also { it.eventualBG = 120.0; it.IOB = 3.5 }
        val off = RtDetails(minPredBG = 110.0, maxBg = 180.0, maxIob = 3.0)
        assertThat(tbr().inRangeCheck(rt, off)!!.holds).isTrue()
        assertThat(tbr().inRangeCheck(rt, off.copy(smbEnabled = true))).isNull()
        val bar = tbr().iobBar(rt, off)!!
        assertThat(bar.above).isTrue()
        assertThat(bar.iobFraction).isGreaterThan(bar.maxFraction)
    }

    @Test
    fun `the rate charts get a U per hour axis at 0, the basal and max basal`() {
        val bars = tbr().noSmbBars(basal = 1.0, requested = 3.0, maxSafe = 2.0)!!
        assertThat(bars.rateAxis).containsExactly(0f to "0.00", 1f to "1.00", 2f to "2.00").inOrder()
    }

    @Test
    fun `the minutes round each step on its own and keep to the limits of the path`() {
        val b = tbr()
        fun steps(u: Double, kind: TbrDetailsBuilder.MinutesKind, basal: Double = 1.0) = b.minutesSteps(u, basal, kind, null, basalApprox = false)!!
        // 60 × 0.86 ÷ 0.60 = 86 min: round( 86 ÷ 30 ) × 30 = 90
        assertThat(steps(0.86, TbrDetailsBuilder.MinutesKind.LOW_GUARD, basal = 0.6).let { listOf(it.whole, it.stepped, it.final) }).containsExactly(86, 90, 90).inOrder()
        // 12 min rounds to 0, but low glucose suspend runs at least 30 min
        assertThat(steps(0.2, TbrDetailsBuilder.MinutesKind.LOW_GUARD).let { listOf(it.stepped, it.final) }).containsExactly(0, 30).inOrder()
        // At most 120 min
        assertThat(steps(3.0, TbrDetailsBuilder.MinutesKind.LOW_TEMP).final).isEqualTo(120)
        // The low path: below 0 min becomes 0, with no steps
        val below = steps(-0.5, TbrDetailsBuilder.MinutesKind.LOW_TEMP)
        assertThat(listOf(below.whole, below.final, below.belowZero, below.stepped)).containsExactly(-30, 0, true, null).inOrder()
        // SMB hold back: 0.85 U at 0.60 U/h is 85 min, 90 in steps, at most 60
        val hold = steps(0.85, TbrDetailsBuilder.MinutesKind.SMB, basal = 0.6)
        assertThat(listOf(hold.rounded, hold.whole, hold.stepped, hold.final)).containsExactly(false, 85, 90, 60).inOrder()
        // Under 30 min: no steps, the lower rate takes over
        assertThat(steps(0.2, TbrDetailsBuilder.MinutesKind.SMB).let { listOf(it.whole, it.stepped, it.final) }).containsExactly(12, null, 12).inOrder()
        // A stored value the numbers do not give is "≈"
        assertThat(b.minutesSteps(0.86, 0.6, TbrDetailsBuilder.MinutesKind.LOW_GUARD, 60, basalApprox = false)!!.approx).isTrue()
        // No basal: no sum
        assertThat(b.minutesSteps(0.86, null, TbrDetailsBuilder.MinutesKind.LOW_GUARD, null, basalApprox = false)).isNull()
    }

    @Test
    fun `low temp below target shows the negative insulin and the rate raised to 0`() {
        val d = RtDetails(algorithmBasal = 1.0, lowTempSet = true, lowTempInsulinReq = -0.8, lowTempSens = 50.0, requestedRate = -0.6, naiveEventualBG = 70.0, deviation = 10.0)
        val s = tbr().build(run(rt(d, rate = 0.0, duration = 30).also { it.eventualBG = 80.0 }), 1.0, null, null)
        assertThat(listOf(s.calc!!.situation, s.decisionAt, s.decisionTone)).containsExactly(TbrSituation.LOW_TEMP, TbrDecisionAt.DELTA, DecisionTone.STOP).inOrder()
        // 1.00 + (−0.80) × 2 = −0.60, then max( 0 , −0.60 ) = 0.00
        val r = s.calc!!.rate!!
        assertThat(listOf(r.basal, r.needed, r.raw, r.clamped, r.pump)).containsExactly("1.00", "-0.80", "-0.60", "0.00", "0.00").inOrder()
        assertThat(listOf(r.raised, r.cut, r.rawApprox)).containsExactly(true, false, false).inOrder()
        assertThat(s.calc!!.fixedMinutes).isTrue()
        // A tap on eventual BG in the needed sum shows how it is made: naive 70 + dev 10 = 80
        val e = s.calc!!.needed!!.eventualSum!!
        assertThat(listOf(e.naive, e.eventual)).containsExactly("70", "80").inOrder()
        assertThat(e.dev).isNotEmpty()
        assertThat(s.reason).isEmpty()
    }

    @Test
    fun `the situation follows the order of the algorithm`() {
        val b = tbr()
        fun at(d: RtDetails) = b.situation(rt(d), d)
        assertThat(at(RtDetails(lowGuardZeroTemp = true, basalInRange = true))).isEqualTo(TbrSituation.LOW_GUARD to TbrDecisionAt.GUARD)
        assertThat(at(RtDetails(cancelBeforeHour = true))).isEqualTo(TbrSituation.CANCEL_HOUR to TbrDecisionAt.GUARD)
        assertThat(at(RtDetails(basalInRange = true))).isEqualTo(TbrSituation.IN_RANGE to TbrDecisionAt.IN_RANGE)
        assertThat(at(RtDetails(basalIobAboveMax = true))).isEqualTo(TbrSituation.IOB_MAX to TbrDecisionAt.IOB)
        assertThat(at(RtDetails(lowTempInsulinReq = -0.5, zeroTempMinutes = 60, worstCaseInsulinReq = 0.5))).isEqualTo(TbrSituation.LOW_ZERO to TbrDecisionAt.DELTA)
        assertThat(at(RtDetails(tempBasalPath = TempBasalPath.SMB_LOW_TEMP, smbHoldBackMinutes = 30))).isEqualTo(TbrSituation.SMB_ZERO to TbrDecisionAt.SMB)
        assertThat(at(RtDetails(tempBasalPath = TempBasalPath.SMB_LOW_TEMP, smbHoldBackMinutes = 12))).isEqualTo(TbrSituation.SMB_LOW to TbrDecisionAt.SMB)
        assertThat(at(RtDetails(tempBasalPath = TempBasalPath.HIGH_TEMP, insulinReqUncapped = -0.2, maxBolus = 0.5))).isEqualTo(TbrSituation.HIGH_NEGATIVE to TbrDecisionAt.SMB)
        // No stored path: nothing to explain
        assertThat(at(RtDetails())).isNull()
    }

    @Test
    fun `hold back bars show asked and pump in all states`() {
        val b = tbr()
        // Under 30 min: 12 min asked, the pump gets 0.60 of basal for 30 min
        val c = b.holdBars(RtDetails(algorithmBasal = 1.0, smbHoldBackInsulin = 0.2, smbHoldBackMinutes = 12), 1.0, true, 0.6, 30)!!
        assertThat(listOf(c.askedFraction, c.pumpFraction, c.pumpRateFraction)).containsExactly(0.2f, 0.5f, 0.6f).inOrder()
        assertThat(c.askedDropped).isFalse()
        // Below one pump step: asked, not set, so the pump bar is full basal
        val small = b.holdBars(RtDetails(algorithmBasal = 1.0, smbHoldBackInsulin = 0.39, smbHoldBackMinutes = 23), 1.0, false, 2.0, 30)!!
        assertThat(small.askedDropped).isTrue()
        assertThat(listOf(small.pumpFraction, small.pumpRateFraction)).containsExactly(0f, 1f).inOrder()
        // 96 min asked: past the bar, the pump stops for 60 min
        val long = b.holdBars(RtDetails(algorithmBasal = 1.0, smbHoldBackInsulin = 1.6, smbHoldBackMinutes = 96), 1.0, true, 0.0, 60)!!
        assertThat(long.askedFraction).isEqualTo(1f)
        assertThat(long.askedOff).isNotNull()
        assertThat(listOf(long.pumpFraction, long.pumpRateFraction)).containsExactly(1f, 0f).inOrder()
        // Above target: nothing asked, nothing held back
        val none = b.holdBars(RtDetails(algorithmBasal = 1.0, smbHoldBackInsulin = -0.05, smbHoldBackMinutes = -3), 1.0, false, null, null)!!
        assertThat(listOf(none.askedFraction, none.pumpFraction)).containsExactly(0f, 0f).inOrder()
        assertThat(none.askedDropped).isFalse()
    }
}
