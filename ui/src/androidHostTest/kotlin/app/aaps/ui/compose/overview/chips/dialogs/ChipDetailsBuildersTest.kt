package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.format.NumberFormat
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.interfaces.aps.APSResult
import app.aaps.core.interfaces.aps.AutosensData
import app.aaps.core.interfaces.aps.AutosensResult
import app.aaps.core.interfaces.aps.IobTotal
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.aps.OapsProfile
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.core.interfaces.aps.TempBasalPath
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.nsclient.ProcessedDeviceStatusData
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.pump.PumpInsulin
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.UnitDoubleKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.shared.tests.generatedTextResolver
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

    private fun source(units: GlucoseUnit, rt: RT? = null): ChipDetailsSource {
        val profileUtil: ProfileUtil = mock()
        whenever(profileUtil.units).thenReturn(units)
        whenever(profileUtil.fromMgdlToUnits(any(), any())).thenAnswer { if (units == GlucoseUnit.MMOL) it.getArgument<Double>(0) / 18.0 else it.getArgument<Double>(0) }
        val loop: Loop = mock()
        val config: Config = mock()
        whenever(config.APS).thenReturn(true)
        whenever(loop.lastRun).thenReturn(rt?.let { r -> Loop.LastRun().also { it.request = mock<APSResult>().also { a -> whenever(a.rawData()).thenReturn(r) } } })
        return ChipDetailsSource(loop, config, mock<ProcessedDeviceStatusData>(), profileUtil, Formatter(), generatedTextResolver("ui" to UiStringsValues::textOf))
    }

    private val preferences: Preferences = mock<Preferences>().also {
        whenever(it.get(DoubleKey.AutosensMin)).thenReturn(0.7)
        whenever(it.get(DoubleKey.AutosensMax)).thenReturn(1.2)
        whenever(it.get(UnitDoubleKey.OverviewLowMark)).thenReturn(72.0)
        whenever(it.get(UnitDoubleKey.OverviewHighMark)).thenReturn(180.0)
    }

    // Target

    private fun target(units: GlucoseUnit) = TargetDetailsBuilder(mock<PersistenceLayer>(), mock<ProfileFunction>(), mock<DateUtil>(), source(units))

    @Test
    fun `target sum in mg-dL adds up`() {
        // (100 − 60) ÷ 1.25 + 60 = 92
        val a = target(GlucoseUnit.MGDL).adjustment(100.0, 92.0, 1.25, null)
        assertThat(listOf(a.profileTarget, a.fixed, a.ratio, a.algorithmTarget, a.floorTarget)).containsExactly("100", "60", "1.25", "92", "80").inOrder()
        assertThat(a.approx).isFalse()
    }

    @Test
    fun `target sum in mmol-L uses 3_3`() {
        val a = target(GlucoseUnit.MMOL).adjustment(100.0, 92.0, 1.25, null)
        assertThat(a.fixed).isEqualTo("3.3")
        assertThat(a.profileTarget).isEqualTo("5.6")
        assertThat(a.algorithmTarget).isEqualTo("5.1")
        assertThat(a.bgUnit).isEqualTo("mmol/L")
    }

    @Test
    fun `target held at 80 shows approx`() {
        // (90 − 60) ÷ 2.0 + 60 = 75, raised to the lowest target 80
        val a = target(GlucoseUnit.MGDL).adjustment(90.0, 80.0, 2.0, null)
        assertThat(a.approx).isTrue()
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
        assertThat(d.factor).isEqualTo("1.00")
        // 8 h weighted: (1.4 × 4 + 0.6 × 4) × 3 = 24
        assertThat(d.tddLast8h.text).isEqualTo("24.0 U")
        assertThat(d.isf).isEqualTo("58")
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
        assertThat(c.deviations.dots24h).hasSize(3)
    }

    // Temp basal

    private fun tbr(units: GlucoseUnit = GlucoseUnit.MGDL) = TbrDetailsBuilder(mock(), mock(), preferences, mock(), source(units))

    private fun rt(details: RtDetails, rate: Double? = null, duration: Int? = null, units: Double? = null) = RT(
        runningDynamicIsf = false, eventualBG = 180.0, targetBG = 100.0, rate = rate, duration = duration, units = units, details = details
    ).also { it.reason.append("reason text") }

    private val highTemp = RtDetails(
        algorithmBasal = 1.0, minPredBG = 160.0, insulinReqSens = 50.0, insulinReqUncapped = 1.2, maxIobLimited = false,
        requestedRate = 3.4, maxSafeBasal = 2.0, tempBasalPath = TempBasalPath.HIGH_TEMP, minGuardBG = 120.0, threshold = 70.0
    )

    @Test
    fun `high temp path shows both steps and what max basal cut`() {
        val s = tbr().build(rt(highTemp, rate = 2.0, duration = 30), null, 1.0, null, null, 0L)
        val needed = s.needed!!
        // (160 − 100) ÷ 50 = 1.20
        assertThat(listOf(needed.lowest, needed.target, needed.isf, needed.insulinReq)).containsExactly("160", "100", "50", "1.20").inOrder()
        assertThat(needed.approx).isFalse()
        // 1.00 + 1.20 × 2 = 3.40 → max 2.00
        assertThat(s.rate!!.rate).isEqualTo("3.40")
        assertThat(s.rate!!.cappedAt).isEqualTo("2.00")
        assertThat(s.notGiven!!.amount).isEqualTo("0.70 U")
        assertThat(s.smbLowTemp).isNull()
        assertThat(s.guard).isNotNull()
        assertThat(s.reason).isEmpty()
    }

    @Test
    fun `smb path shows the low temp and the rate without smb`() {
        val d = highTemp.copy(tempBasalPath = TempBasalPath.SMB_LOW_TEMP, requestedRate = 1.6, naiveEventualBG = 60.0, minIOBPredBG = 80.0)
        val s = tbr().build(rt(d, rate = 0.0, duration = 30, units = 0.3), null, 1.0, null, null, 0L)
        assertThat(s.smbLowTemp!!.rate).isEqualTo("0.00")
        assertThat(s.noSmbRate!!.text).isEqualTo("1.60")
        assertThat(s.notGiven).isNull()
        assertThat(s.smbGiven).isEqualTo("0.30 U")
    }

    @Test
    fun `other path shows only the reason`() {
        val s = tbr().build(rt(RtDetails(algorithmBasal = 1.0, maxSafeBasal = 2.0), rate = 0.0, duration = 30), null, 1.0, null, null, 0L)
        assertThat(s.needed).isNull()
        assertThat(s.rate).isNull()
        assertThat(s.reason).isEqualTo("reason text")
    }

    @Test
    fun `max iob limit hides the sums`() {
        val s = tbr().build(rt(highTemp.copy(maxIobLimited = true), rate = 2.0, duration = 30), null, 1.0, null, null, 0L)
        assertThat(s.needed).isNull()
    }

    @Test
    fun `client without details shows the bars only`() {
        val s = tbr().build(RT(runningDynamicIsf = false, rate = 1.5, duration = 30), null, 1.0, null, null, 0L)
        assertThat(s.algorithmBasal).isNull()
        assertThat(s.maxBasal).isEmpty()
        assertThat(s.needed).isNull()
        assertThat(s.maxBasalSource).isEmpty()
    }

    @Test
    fun `max basal source line on the master`() {
        val p: OapsProfile = mock()
        whenever(p.max_basal).thenReturn(2.0)
        whenever(p.max_daily_safety_multiplier).thenReturn(3.0)
        whenever(p.max_daily_basal).thenReturn(0.8)
        whenever(p.current_basal_safety_multiplier).thenReturn(4.0)
        whenever(p.current_basal).thenReturn(0.6)
        val s = tbr().build(rt(highTemp), p, 0.6, null, null, 0L)
        assertThat(s.maxBasalSource).isEqualTo("Max basal 2.00 = smallest of: setting 2.00, 3 × 0.80 = 2.40, 4 × 0.60 = 2.40")
    }

    @Test
    fun `temp basal numbers in mmol-L`() {
        val s = tbr(GlucoseUnit.MMOL).build(rt(highTemp, rate = 2.0, duration = 30), null, 1.0, null, null, 0L)
        assertThat(s.needed!!.lowest).isEqualTo("8.9")
        assertThat(s.needed!!.isf).isEqualTo("2.8")
    }

    // COB

    private fun cob() = CobDetailsBuilder(mock(), mock(), source(GlucoseUnit.MGDL))

    @Test
    fun `cob without a meal shows only the lines`() {
        val s = cob().build(emptyList(), "0 g", 10.0)
        assertThat(s.meals).isEmpty()
        assertThat(s.lines).hasSize(3)
    }

    @Test
    fun `cob with a meal shows the sum of the last 5 min`() {
        fun data(time: Long, deviation: Double, absorbed: Double, failOver: Boolean): AutosensData = mock<AutosensData>().also {
            whenever(it.time).thenReturn(time)
            whenever(it.deviation).thenReturn(deviation)
            whenever(it.usedMinCarbsImpact).thenReturn(8.0)
            whenever(it.this5MinAbsorption).thenReturn(absorbed)
            whenever(it.failOverToMinAbsorptionRate).thenReturn(failOver)
            whenever(it.sens).thenReturn(50.0)
            whenever(it.activeCarbsList).thenReturn(mutableListOf(AutosensData.CarbsInPast(time = 0L, carbs = 40.0, remaining = 30.0)))
        }
        // max(5, 8) × 10 ÷ 50 = 1.6 g per 5 min, × 12 = 19 g/h
        val s = cob().build(listOf(data(0L, 10.0, 2.0, false), data(300_000L, 5.0, 1.6, true)), "30 g", 10.0)
        assertThat(s.meals.single().text).isEqualTo("30 / 40 g")
        assertThat(listOf(s.deviation, s.minDeviation, s.isf, s.per5min, s.rate)).containsExactly("5.0", "8.0", "50", "1.6", "19").inOrder()
        assertThat(s.approx).isFalse()
        assertThat(s.chart.points.last().minUsed).isTrue()
    }

    // IOB

    @Test
    fun `iob curve splits bolus and basal`() {
        val b = IobDetailsBuilder(mock(), mock(), source(GlucoseUnit.MGDL))
        val curve = b.curve(listOf(IobTotal(0L).also { it.iob = 1.0; it.basaliob = -0.2 }, IobTotal(300_000L).also { it.iob = 0.5; it.basaliob = 0.0 }))!!
        assertThat(curve.points).hasSize(2)
        // Nothing below 0: zero is the bottom
        assertThat(curve.zeroY).isEqualTo(0f)
        assertThat(curve.points.first().bolusY).isGreaterThan(curve.points.first().totalY)
    }
}
