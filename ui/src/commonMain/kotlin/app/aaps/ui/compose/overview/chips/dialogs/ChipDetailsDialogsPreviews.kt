package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.model.TT
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import kotlin.math.ln

/** Made-up example values, the numbers of the approved mockup. Also used by the tests. */
internal object ChipDetailsSamples {

    private val ratioTicks = listOf(ScaleTick(0f, "0.7"), ScaleTick(1f / 3f, "1.0"), ScaleTick(5f / 9f, "1.2"), ScaleTick(1f, "1.6"))

    /** A ratio 0.7..1.6 as a height of the 24 h chart. */
    private fun ratioY(ratio: Double) = ((ratio - 0.7) / 0.9).toFloat()

    /** Sorted deviation heights (0.5 = 0) as columns above and below 0. */
    private fun deviationColumns(heights: List<Float>, medianY: Float) = DeviationColumns(
        positive = heights.mapIndexed { i, y -> ChartPoint(i / (heights.size - 1f), maxOf(y, 0.5f)) },
        negative = heights.mapIndexed { i, y -> ChartPoint(i / (heights.size - 1f), minOf(y, 0.5f)) },
        medianY = medianY
    )

    val autosens = AutosensDetailsUiState(
        lines = listOf(DialogLine("Autosens Value: 100%"), DialogLine("Autosens in algorithm: 115%", emphasis = LineEmphasis.VALUE)),
        calc = AutosensCalc(
        autosensValue = "100%",
        bgUnit = "mmol/L",
        deviations = DeviationStrips(
            period8h = deviationColumns(listOf(0.28f, 0.37f, 0.43f, 0.47f, 0.5f, 0.51f, 0.52f, 0.54f, 0.55f, 0.58f, 0.62f, 0.67f, 0.73f, 0.81f), 0.525f),
            period24h = deviationColumns(listOf(0.2f, 0.28f, 0.33f, 0.38f, 0.42f, 0.45f, 0.47f, 0.49f, 0.5f, 0.52f, 0.54f, 0.56f, 0.6f, 0.63f, 0.67f, 0.73f, 0.8f), 0.5f),
            zeroY = 0.5f,
            yTicks = listOf(ScaleTick(0.17f, "−0.4"), ScaleTick(0.5f, "0"), ScaleTick(0.83f, "0.4"))
        ),
        period8h = AutosensPeriod(median = "0.02", isf = "5.6", maxBasal = "0.80", ratio = "1.05"),
        period24h = AutosensPeriod(median = "0.00", isf = "5.6", maxBasal = "0.80", ratio = "1.00"),
        autosensRatio = "1.00",
        minLabel = "0.70",
        maxLabel = "1.20"
        ),
        tdd = AutosensTdd(
        insulinRatio = "1.49",
        insulinLast24h = BarValue("38.2 U", 1f),
        insulin7dAvg = BarValue("25.6 U", 0.67f),
        carbsRatio = "1.49",
        carbsLast24h = BarValue("268 g", 1f),
        carbs7dAvg = BarValue("180 g", 0.67f),
        carbsFactor = "1.29",
        algorithmRatio = "1.15",
        algorithmPercent = "115%",
        scale = RatioScale(bandStart = null, bandEnd = null, one = 0.417f, result = 0.542f, minLabel = "0.70", maxLabel = "1.20", oneLabel = "1.00")
        ),
        history = RatioHistory(
            autosens = listOf(1.02, 1.04, 1.06, 1.05, 1.02, 1.0, 0.99, 1.01, 1.02, 1.03, 1.02, 1.02, 1.0).mapIndexed { i, r -> ChartPoint(i / 12f, ratioY(r)) },
            algorithm = (0..12).map { ChartPoint(it / 12f, ratioY(1.05 + 0.1 * it / 12)) },
            bandLow = ratioY(0.7),
            bandHigh = ratioY(1.2),
            xTicks = listOf(ScaleTick(0f, "−24h"), ScaleTick(0.5f, "−12h"), ScaleTick(1f, "now")),
            yTicks = ratioTicks,
            bandLowLabel = "0.70",
            bandHighLabel = "1.20",
            autosensNow = "1.00",
            algorithmNow = "1.15"
        )
    )

    /** ISF of the dynamic ISF formula, for the sample curves. */
    private fun isf(k: Double, bg: Double, divisor: Double): Double = k / (30.9 * 0.55 * ln(bg / divisor + 1))

    private fun isfCurve(k: Double, divisor: Double, bgMin: Double, bgMax: Double, isfMin: Double, isfMax: Double, bgNow: Double): Pair<List<ChartPoint>, ChartPoint> {
        fun point(bg: Double) = ChartPoint(((bg - bgMin) / (bgMax - bgMin)).toFloat(), ((isf(k, bg, divisor) - isfMin) / (isfMax - isfMin)).toFloat())
        val points = (0..20).map { point(bgMin + (bgMax - bgMin) * it / 20) }
        return points to point(bgNow)
    }

    private val isfAverageValues = listOf(5.0, 4.8, 5.2, 5.6, 5.3, 4.7, 4.6, 4.9, 5.2, 5.0, 4.9, 5.3, 5.6)

    private fun average(yMin: Double, yMax: Double, values: List<Double>, average: Double) = IsfAverage(
        points = values.mapIndexed { i, v -> ChartPoint(i / (values.size - 1f), ((v - yMin) / (yMax - yMin)).toFloat()) },
        averageY = ((average - yMin) / (yMax - yMin)).toFloat(),
        current = ChartPoint(1f, ((values.last() - yMin) / (yMax - yMin)).toFloat()),
        xTicks = listOf(ScaleTick(0f, "−24h"), ScaleTick(0.5f, "−12h"), ScaleTick(1f, "now")),
        yTicks = listOf(ScaleTick(0f, yMin.toString()), ScaleTick(1f, yMax.toString())),
        sum = "1469",
        count = "288",
        averageIsf = "5.1",
        nowIsf = "5.6"
    )

    val isfMmol: IsfDetailsUiState = isfCurve(100.0, 3.6, 4.0, 15.0, 3.0, 8.0, 6.7).let { (points, current) ->
        IsfDetailsUiState(
            lines = listOf(
                DialogLine("Profile ISF: 6.0"),
                DialogLine("Variable ISF: 5.6", emphasis = LineEmphasis.VARIABLE),
                DialogLine("Average ISF for Calculator and Carbs Absorption: 5.1", emphasis = LineEmphasis.AVERAGE)
            ),
            dynamic = IsfDynamic(
            tdd = "30.9 U",
            tddLast8h = BarValue("31.3 U", 0.87f, "33%"),
            last4h = "1.2",
            last8to4h = "0.9",
            tdd1d = BarValue("36.0 U", 1f, "33%"),
            tdd7dAvg = BarValue("25.6 U", 0.71f, "34%"),
            curve = IsfCurve(
                points = points,
                current = current,
                xTicks = listOf(ScaleTick(0f, "4"), ScaleTick(current.x, "6.7"), ScaleTick(0.545f, "10"), ScaleTick(1f, "15")),
                yTicks = listOf(ScaleTick(0f, "3"), ScaleTick(0.4f, "5"), ScaleTick(1f, "8"))
            ),
            k = "100",
            tddValue = "30.9",
            adjustment = "0.55",
            profileFactor = "1.00",
            bgTerm = "1.05",
            isf = "5.6",
            bg = "6.7",
            divisor = "3.6"
            ),
            bgUnit = "mmol/L",
            average = average(4.0, 7.0, isfAverageValues, 5.1)
        )
    }

    val isfMgdl: IsfDetailsUiState = isfCurve(1800.0, 65.0, 72.0, 270.0, 54.0, 144.0, 121.0).let { (points, current) ->
        IsfDetailsUiState(
            lines = listOf(DialogLine("Profile ISF: 108"), DialogLine("Variable ISF: 101", emphasis = LineEmphasis.VARIABLE)),
            dynamic = IsfDynamic(
            tdd = "30.9 U",
            tddLast8h = BarValue("31.3 U", 0.87f, "33%"),
            last4h = "1.2",
            last8to4h = "0.9",
            tdd1d = BarValue("36.0 U", 1f, "33%"),
            tdd7dAvg = BarValue("25.6 U", 0.71f, "34%"),
            curve = IsfCurve(
                points = points,
                current = current,
                xTicks = listOf(ScaleTick(0f, "72"), ScaleTick(current.x, "121"), ScaleTick(1f, "270")),
                yTicks = listOf(ScaleTick(0f, "54"), ScaleTick(1f, "144"))
            ),
            k = "1800",
            tddValue = "30.9",
            adjustment = "0.55",
            profileFactor = "1.00",
            bgTerm = "1.05",
            isf = "101",
            bg = "121",
            divisor = "65"
            ),
            bgUnit = "mg/dL",
            // The newest loop result has no variable ISF: profile ISF is used, no average part.
            average = null
        )
    }

    private val targetTicks = (3..8).map { ScaleTick((it - 3) / 5f, it.toString()) }

    val target = TargetDetailsUiState(
        lines = listOf(DialogLine("Profile target: 5.6"), DialogLine("Target in algorithm: 4.8", emphasis = LineEmphasis.VALUE)),
        adjustment = TargetAdjustment(
            bgUnit = "mmol/L",
            profilePosition = 0.52f,
            algorithmPosition = 0.36f,
            floorPosition = 0.28f,
            ticks = targetTicks,
            profileTarget = "5.6",
            algorithmTarget = "4.8",
            floorTarget = "4.4",
            fixed = "3.3",
            ratio = "1.49"
        ),
        history = TargetHistory(
            profile = listOf(listOf(ChartPoint(0f, 0.8f), ChartPoint(0.4f, 0.8f)), listOf(ChartPoint(0.6f, 0.8f), ChartPoint(1f, 0.8f))),
            algorithm = listOf((0..4).map { ChartPoint(it / 10f, 0.55f - 0.05f * it / 4) }, (6..10).map { ChartPoint(it / 10f, 0.5f - 0.1f * (it - 6) / 4) }),
            tempTargets = listOf(TempTargetPart(listOf(ChartPoint(0.42f, 0.95f), ChartPoint(0.58f, 0.95f)), TT.Reason.ACTIVITY)),
            floorY = 0.2f,
            xTicks = listOf(ScaleTick(0f, "−24h"), ScaleTick(0.5f, "−12h"), ScaleTick(1f, "now")),
            yTicks = listOf(ScaleTick(0f, "4"), ScaleTick(0.5f, "5"), ScaleTick(1f, "6")),
            bgUnit = "mmol/L",
            profileTarget = "5.6",
            currentTarget = "4.8",
            floorTarget = "4.4"
        )
    )

    val targetMgdl = TargetDetailsUiState(
        lines = listOf(DialogLine("Profile target: 100"), DialogLine("Target in algorithm: 87", emphasis = LineEmphasis.VALUE)),
        adjustment = TargetAdjustment(
            bgUnit = "mg/dL",
            profilePosition = 0.5f,
            algorithmPosition = 0.37f,
            floorPosition = 0.3f,
            ticks = listOf(ScaleTick(0f, "50"), ScaleTick(0.5f, "100"), ScaleTick(1f, "150")),
            profileTarget = "100",
            algorithmTarget = "87",
            floorTarget = "80",
            fixed = "60",
            ratio = "1.49"
        )
    )

    /** Temp target running: no adjustment, only the lines. */
    val targetUnchanged = TargetDetailsUiState(
        lines = listOf(DialogLine("Profile target: 5.6"), DialogLine("Target in algorithm: 4.4 (temp target)", emphasis = LineEmphasis.VALUE))
    )

    /** Temp target running, with the box and the 24 h chart. */
    val targetTempTarget = TargetDetailsUiState(
        lines = listOf(DialogLine("Temp Target: 4.4 mmol/L"), DialogLine("Target in algorithm: 4.4 mmol/L", emphasis = LineEmphasis.VALUE)),
        tempTarget = StateBoxState("Temp target active: Eating soon", "4.4 mmol/L until 14:30", StateTone.NEUTRAL),
        tempTargetReason = TT.Reason.EATING_SOON,
        history = TargetHistory(
            profile = listOf(listOf(ChartPoint(0f, 0.6f), ChartPoint(0.9f, 0.6f))),
            algorithm = listOf((0..9).map { ChartPoint(it / 10f, 0.6f) }),
            tempTargets = listOf(TempTargetPart(listOf(ChartPoint(0.92f, 0.2f), ChartPoint(1f, 0.2f)), TT.Reason.EATING_SOON)),
            floorY = 0.1f,
            xTicks = listOf(ScaleTick(0f, "−24h"), ScaleTick(0.5f, "−12h"), ScaleTick(1f, "now")),
            yTicks = listOf(ScaleTick(0f, "4"), ScaleTick(0.5f, "5"), ScaleTick(1f, "6")),
            bgUnit = "mmol/L",
            profileTarget = "5.6",
            currentTarget = "4.4",
            floorTarget = "4.4",
            currentReason = TT.Reason.EATING_SOON
        )
    )

    private val iobBolus = listOf(0.70f, 0.62f, 0.42f, 0.23f, 0.09f, 0.01f)
    private val iobTotal = listOf(0.92f, 0.79f, 0.52f, 0.29f, 0.12f, 0.01f)

    val iob = IobDetailsUiState(
        lines = listOf(DialogLine("Bolus IOB: 0.70 U"), DialogLine("Basal IOB: 0.22 U"), DialogLine("IOB: 0.92 U", emphasis = LineEmphasis.VALUE)),
        bolus = "0.70",
        basal = "0.22",
        total = "0.92",
        totalText = "0.92 U",
        now = IobNowBar(zero = 0.08f, bolusEnd = 0.68f, basalEnd = 0.92f, total = 0.92f),
        curve = IobCurve(
            points = iobBolus.indices.map { IobCurvePoint(it / 5f, iobBolus[it], iobTotal[it], 0f) },
            zeroY = 0f,
            xTicks = listOf(ScaleTick(0f, "now"), ScaleTick(0.2f, "+1h"), ScaleTick(0.4f, "+2h"), ScaleTick(0.6f, "+3h"), ScaleTick(0.8f, "+4h"), ScaleTick(1f, "+5h")),
            yTicks = listOf(ScaleTick(0f, "0"), ScaleTick(1f, "1"))
        )
    )

    /** BG 4..16 mmol/L as a height of the prediction chart. */
    private fun bgY(bg: Double) = ((bg - 3.0) / 14.0).toFloat()

    private fun curve(vararg bg: Double) = bg.mapIndexed { i, v -> ChartPoint(i / (bg.size - 1f), bgY(v)) }

    private val prediction = PredictionChart(
        iob = curve(6.2, 6.4, 5.2, 4.3, 3.7, 3.4, 3.2, 3.2),
        zt = curve(6.2, 6.3, 5.0, 4.0, 3.4, 3.1, 3.0, 3.0),
        cob = curve(6.2, 7.0, 8.0, 9.6, 11.6, 13.8, 15.2, 16.0),
        uam = curve(6.2, 7.5, 7.6, 7.1, 6.8, 6.7, 6.7, 6.7),
        targetY = bgY(4.8),
        rangeLowY = bgY(3.9),
        rangeHighY = bgY(10.0),
        markers = listOf(
            PredictionMarker(ChartPoint(0f, bgY(6.2)), "6.2", MarkerKind.LOWEST, PredictionCurve.COB, second = PredictionCurve.UAM, name = "COB/UAM: lowest of the whole line"),
            PredictionMarker(ChartPoint(1f, bgY(16.0)), "16.0", MarkerKind.EVENTUAL, PredictionCurve.COB, name = "COB: eventual"),
            PredictionMarker(ChartPoint(4f / 7, bgY(13.8)), "13.8", MarkerKind.LOWEST_AFTER_START, PredictionCurve.COB, name = "COB: lowest after 90 min"),
            PredictionMarker(ChartPoint(1f, bgY(3.2)), "3.2", MarkerKind.EVENTUAL, PredictionCurve.IOB, name = "IOB: eventual"),
            PredictionMarker(ChartPoint(1f, bgY(3.0)), "3.0", MarkerKind.EVENTUAL, PredictionCurve.ZT, name = "ZT: eventual"),
            PredictionMarker(ChartPoint(1f, bgY(6.7)), "6.7", MarkerKind.EVENTUAL, PredictionCurve.UAM, name = "UAM: eventual")
        ),
        starts = listOf(PredictionStart(4f / 7, "IOB/COB ↓", "From 90 min on, the lowest IOB/COB value counts for Pred ↓."), PredictionStart(2f / 7, "UAM ↓", "From 60 min on, the lowest UAM value counts for Pred ↓.")),
        targetInfo = "Target 4.8: the middle of min BG 4.4 and max BG 5.2, your target range.",
        xTicks = listOf(ScaleTick(0f, "now"), ScaleTick(0.25f, "+1h"), ScaleTick(0.5f, "+2h"), ScaleTick(0.75f, "+3h"), ScaleTick(1f, "+4h")),
        yTicks = listOf(ScaleTick(bgY(4.0), "4"), ScaleTick(bgY(10.0), "10"), ScaleTick(bgY(16.0), "16")),
        target = "4.8",
        lowest = "9.6",
        eventual = "16.0",
        naive = NaiveEventual(point = ChartPoint(1f, bgY(1.6)), bg = "6.7", iob = "0.92", isf = "5.6", value = "1.6")
    )

    /** Rate 0..2.5 U/h as a height of the basal chart. */
    private fun rateY(rate: Double) = (rate / 2.5).toFloat()

    /** −3 h … +30 min: now is at 3 / 3.5 of the width. */
    private const val NOW_X = 3f / 3.5f

    private fun basal(newTemp: Double, noSmb: Double?) = BasalChart(
        profile = listOf(ChartPoint(0f, rateY(0.6)), ChartPoint(1f, rateY(0.6))),
        delivered = listOf(
            ChartPoint(0f, rateY(0.6)), ChartPoint(1f / 3.5f, rateY(1.4)), ChartPoint(2f / 3.5f, rateY(0.35)), ChartPoint(NOW_X, rateY(0.35))
        ),
        nowX = NOW_X,
        newTempEndX = 1f,
        newTempY = rateY(newTemp),
        newTempRate = if (newTemp == 0.0) "0 U/h" else "$newTemp U/h",
        newTempDuration = "30 min",
        noSmbY = noSmb?.let { rateY(it) },
        noSmbRate = noSmb?.toString().orEmpty(),
        xTicks = listOf(ScaleTick(0f, "−3h"), ScaleTick(1f / 3.5f, "−2h"), ScaleTick(2f / 3.5f, "−1h"), ScaleTick(NOW_X, "now")),
        yTicks = listOf(ScaleTick(0f, "0"), ScaleTick(0.8f, "2"))
    )

    /** High temp path, no SMB: basal + 2 × insulinReq. */
    val tbrHighTemp = TbrDetailsUiState(
        tempSet = true,
        maxBasalSource = MaxBasalSource(
            allowed = "2.00", dailyFactor = "3", maxDaily = "0.80", fromDaily = "2.40", currentFactor = "4", current = "0.60", fromCurrent = "2.40", result = "2.00", used = 0
        ),
        lines = listOf(DialogLine("Profile basal: 0.60 U/h"), DialogLine("Basal in algorithm: 0.89 U/h"), DialogLine("Temp basal: 2.0 U/h · 30 min", emphasis = LineEmphasis.VALUE)),
        profileBasal = BarValue("0.60", 0.24f),
        algorithmBasal = BarValue("0.89", 0.36f),
        tempBar = BarValue("2.00 · 30m", 0.8f),
        state = StateBoxState("High temp · 2.00 U/h · 30 min", "More insulin is needed.", StateTone.ACTIVE),
        decisionAt = TbrDecisionAt.IOB,
        decisionTone = DecisionTone.BASAL,
        maxBasalFraction = 0.8f,
        maxBasal = "2.0 U/h",
        prediction = prediction,
        iobBar = TbrIobBar(iob = "1.20 U", max = "max 3.00 U", zero = 0f, iobFraction = 0.35f, maxFraction = 0.87f, above = false),
        inRange = TbrCheck(TbrCheckKind.IN_RANGE, "16.0", "9.6", "7.8", leftUsed = false, holds = false),
        calc = TbrCalc(
            situation = TbrSituation.HIGH_NO_SMB,
            needed = TbrNeeded(
                lowest = "9.6", target = "4.8", isf = "5.6", insulinReq = "0.86", insulinReqText = "0.86 U",
                predLow = PredLowSource(
                    branch = PredLowBranch.IOB,
                    minPred = "9.6",
                    branchStep = PredLowStep(true, listOf(PredLowBar(PredLowTerm.IOB, "9.6", 0.4f, true)), "9.6", 0.4f),
                    avgStep = PredLowStep(false, listOf(PredLowBar(PredLowTerm.IOB, "9.6", 0.4f, true), PredLowBar(PredLowTerm.AVERAGE, "12.8", 0.6f, false)), "9.6", 0.4f),
                    // The step of the sum: min( Pred ↓ 9.6 , eventual 16.0 ) = 9.6
                    lowestStep = PredLowStep(false, listOf(PredLowBar(PredLowTerm.PRED_LOW, "9.6", 0.4f, true), PredLowBar(PredLowTerm.EVENTUAL, "16.0", 0.9f, false)), "9.6", 0.4f)
                )
            ),
            rate = TbrRateSteps(basal = "0.89", needed = "0.86", raw = "2.61", maxBasal = "2.00", clamped = "2.00", cut = true, pump = "2.00"),
            fixedMinutes = true
        ),
        rateBars = TbrRateBars(askedFraction = 0.5f, askedMinutes = 30, asked = "2.61 U/h", askedRateFraction = 2.93f, pumpFraction = 0.5f, pumpRateFraction = 2.25f, pump = "2.0 U/h", maxRateFraction = 2.25f, showTick = false),
        guardBar = SmbGuardBar(
            points = listOf(GuardBarMark(0.55f, "6.4", PredictionCurve.IOB, partOfGuard = true)),
            lowFraction = 0.1f, low = "3.5", guardFraction = 0.55f, guard = "6.4", allowed = true,
            guardFrom = listOf(PredictionCurve.IOB), minBgFraction = 0.4f, minBg = "5.6", eventualFraction = 1f, eventual = "16.0", eventualOff = true
        ),
        delta = DeltaCheck(
            maxDelta = null,
            minDelta = DeltaRow(value = "0.05", limit = "-0.10", zero = 0.6f, valueFraction = 0.65f, limitFraction = 0.5f),
            smbLine = "SMB off: no SMB rule on"
        ),
        basal = basal(newTemp = 2.0, noSmb = null)
    )

    /** SMB path: the SMB is given and the loop holds back basal: a lower rate for 30 min. */
    val tbrSmb = tbrHighTemp.copy(
        lines = listOf(DialogLine("Profile basal: 0.60 U/h"), DialogLine("Basal in algorithm: 0.89 U/h"), DialogLine("Temp basal: 0.14 U/h · 30 min", emphasis = LineEmphasis.VALUE)),
        tempBar = BarValue("0.14 · 30m", 0.06f),
        state = StateBoxState("Temp below basal · 0.14 U/h · 30 min", "With the SMB, basal is held back.", StateTone.ACTIVE),
        decisionAt = TbrDecisionAt.SMB,
        delta = DeltaCheck(
            maxDelta = null,
            minDelta = DeltaRow(value = "0.05", limit = "-0.10", zero = 0.6f, valueFraction = 0.65f, limitFraction = 0.5f),
            minUsed = false,
            smbLine = "SMB on"
        ),
        smbLowTemp = TbrSmbLowTemp(
            naive = "1.6", minIob = "3.2", target = "4.8",
            average = "2.4", naiveFraction = 0.08f, minIobFraction = 0.46f, averageFraction = 0.27f, targetFraction = 0.83f
        ),
        calc = TbrCalc(
            situation = TbrSituation.SMB_LOW,
            hold = TbrHoldBack(target = "4.8", average = "2.4", isf = "6.2", insulin = "0.23", lowRate = TbrLowRate(basal = "0.89", minutes = "23", rate = "0.21")),
            minutes = TbrMinutesSteps(insulin = "0.23", basal = "0.60", whole = 23, final = 23, axis = 60, info = "30 min or more: a zero temp in steps of 30 min, at most 60 min. Less than 30 min: a temp of 30 min with a lower rate, rounded to 0.01 U/h."),
            fixedMinutes = true
        ),
        rateBars = TbrRateBars(askedFraction = 23 / 60f, askedMinutes = 23, asked = "-0.23 U · 23 min", pumpFraction = 0.5f, pumpRateFraction = 0.23f, pump = "-0.23 U · 30 min",
            askedInfo = "The SMB route asks to hold back 0.23 U: 23 min of the profile basal 0.60 U/h.", pumpInfo = "The pump holds back 0.23 U: 0.14 U/h for 30 min.", hold = true),
        basal = basal(newTemp = 0.0, noSmb = 2.0)
    )

    /** Low glucose suspend: the guard is below the low limit, a zero temp of 90 min. */
    val tbrOtherPath = tbrHighTemp.copy(
        lines = listOf(DialogLine("Profile basal: 0.60 U/h"), DialogLine("Temp basal: 0.00 U/h", emphasis = LineEmphasis.VALUE)),
        tempBar = BarValue("0.00 · 90m", 0f),
        state = StateBoxState("Zero temp · 0.00 U/h · 90 min", "BG or the guard is below the low limit.", StateTone.BAD),
        decisionAt = TbrDecisionAt.GUARD,
        decisionTone = DecisionTone.STOP,
        guardBar = SmbGuardBar(
            points = listOf(GuardBarMark(0.3f, "3.6", PredictionCurve.IOB, partOfGuard = true)),
            lowFraction = 0.36f, low = "3.9", guardFraction = 0.3f, guard = "3.6", allowed = false,
            guardFrom = listOf(PredictionCurve.IOB), minBgFraction = 0.7f, minBg = "5.6", eventualFraction = 0.5f, eventual = "4.4", eventualOk = false
        ),
        // No carbs, UAM off: the IOB line is the guard
        mix = SmbGuardMix(
            parts = listOf(PredictionCurve.IOB to "3.6"), guard = "3.6", iobOnly = true,
            eventual = SmbEventual(naive = "4.0", dev = "0.4", cob = null, uam = null, eventual = "4.4", from = null, minDelta = "0.05")
        ),
        calc = TbrCalc(
            situation = TbrSituation.LOW_GUARD,
            lowGuard = TbrLowGuard(value = "3.6", isBg = false, low = "3.9", target = "5.5", guard = "3.6", isf = "2.2", worstCase = "0.86"),
            minutes = TbrMinutesSteps(insulin = "0.86", basal = "0.60", rounded = true, whole = 86, stepped = 90, lo = 30, hi = 120, final = 90,
                info = "The zero temp is set in steps of 30 min: at least 30 min, at most 120 min.")
        ),
        rateBars = null,
        reason = ""
    )

    private val cobDeviations = listOf(0.1, -0.2, 0.3, 0.2, 0.0, 0.4, 1.0, 1.2, 1.4, 1.3, 1.2, 1.0, 0.8, 0.7, 0.6, 0.56)

    /** Deviation −0.5..1.5 as a height of the deviation chart. */
    private fun devY(dev: Double) = ((dev + 0.5) / 2.0).toFloat()

    val cob = CobDetailsUiState(
        lines = listOf(
            DialogLine("Carbs: 60 g"),
            DialogLine("COB: 26(10) g", emphasis = LineEmphasis.VALUE),
            DialogLine("Absorption now: 13 g/h")
        ),
        cob = "26(10) g",
        meals = listOf(
            CobMeal(absorbed = 0.85f, remaining = 0.15f, text = "6 / 40 g"),
            CobMeal(absorbed = 0f, remaining = 0.5f, future = 0.25f, text = "20 / 20(10) g")
        ),
        bgUnit = "mmol/L",
        chart = CobChart(
            points = cobDeviations.indices.map { i ->
                CobPoint(
                    x = i / (cobDeviations.size - 1f),
                    deviationY = devY(cobDeviations[i]),
                    minUsed = cobDeviations[i] < 0.44,
                    absorptionY = devY(0.0) + (1f - devY(0.0)) * (maxOf(cobDeviations[i], 0.44) / 1.5).toFloat(),
                    minDeviationY = devY(0.44)
                )
            },
            zeroY = devY(0.0),
            mealX = listOf(0f, 0.8f),
            xTicks = listOf(ScaleTick(0.33f, "−2h"), ScaleTick(0.66f, "−1h"), ScaleTick(1f, "now")),
            deviationTicks = listOf(ScaleTick(devY(0.0), "0"), ScaleTick(devY(1.0), "1"))
        ),
        hours = listOf(
            CobHour("12:25 · 35 min", BarValue("10 g/h", 0.4f), 0.38f),
            CobHour("13:00", BarValue("25 g/h", 1f), 0.3f)
        ),
        deviation = "0.56",
        minDeviation = "0.44",
        ic = "10",
        isf = "5.1",
        per5min = "1.1",
        rate = "13"
    )
}

@Preview(showBackground = true)
@Composable
internal fun AutosensDetailsDialogPreview() {
    MaterialTheme { AutosensDetailsDialog(ChipDetailsSamples.autosens, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun IsfDetailsDialogMmolPreview() {
    MaterialTheme { IsfDetailsDialog(ChipDetailsSamples.isfMmol, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun IsfDetailsDialogMgdlPreview() {
    MaterialTheme { IsfDetailsDialog(ChipDetailsSamples.isfMgdl, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun TargetDetailsDialogPreview() {
    MaterialTheme { TargetDetailsDialog(ChipDetailsSamples.target, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun TargetDetailsDialogMgdlPreview() {
    MaterialTheme { TargetDetailsDialog(ChipDetailsSamples.targetMgdl, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun TargetDetailsDialogUnchangedPreview() {
    MaterialTheme { TargetDetailsDialog(ChipDetailsSamples.targetUnchanged, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun TargetDetailsDialogTempTargetPreview() {
    MaterialTheme { TargetDetailsDialog(ChipDetailsSamples.targetTempTarget, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun IobDetailsDialogPreview() {
    MaterialTheme { IobDetailsDialog(ChipDetailsSamples.iob, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun TbrDetailsDialogHighTempPreview() {
    MaterialTheme { TbrDetailsDialog(ChipDetailsSamples.tbrHighTemp, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun TbrDetailsDialogSmbPreview() {
    MaterialTheme { TbrDetailsDialog(ChipDetailsSamples.tbrSmb, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun TbrDetailsDialogOtherPathPreview() {
    MaterialTheme { TbrDetailsDialog(ChipDetailsSamples.tbrOtherPath, onDismiss = {}) }
}

@Preview(showBackground = true)
@Composable
internal fun CobDetailsDialogPreview() {
    MaterialTheme { CobDetailsDialog(ChipDetailsSamples.cob, onDismiss = {}) }
}
