package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.model.BS
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Builds the SMB details of the SMB dialog from the newest loop run: what `DetermineBasalSMB` stored
 * ([RtDetails]) and what was really given. "SMB given" only when the pump
 * gave one in this run.
 */
@Inject
class SmbDetailsBuilder(
    private val persistenceLayer: PersistenceLayer,
    private val tbrDetailsBuilder: TbrDetailsBuilder,
    private val source: ChipDetailsSource
) {

    suspend fun build(): SmbDetailsUiState {
        val now = source.dateUtil.now()
        val smbs = persistenceLayer.getBolusesFromTime(now - T.hours(1).msecs(), true)
            .filter { it.type == BS.Type.SMB && it.isValid }
            .map { it.timestamp to it.amount }
        return build(source.loopRun(), smbs, now)
    }

    /** @param smbs the SMBs of the last hour (time, U), oldest first */
    internal fun build(run: LoopRunInfo?, smbs: List<Pair<Long, Double>>, now: Long): SmbDetailsUiState {
        val rh = source.rh
        val df = source.decimalFormatter
        val rt = run?.rt
        val d = rt?.details
        val given = run?.smbGiven
        val asked = rt?.units?.takeIf { it > 0.0 }
        val lines = buildList {
            if (run == null) add(source.noDataLine())
            else {
                add(source.runLine(run.time))
                add(
                    when {
                        given != null -> DialogLine(rh.gs(UiStrings.chip_details_smb_given, source.insulinUnits(given)), LineEmphasis.VALUE)
                        asked != null -> DialogLine(rh.gs(UiStrings.chip_details_smb_asked_not_given, source.insulinUnits(asked)))
                        else          -> DialogLine(rh.gs(UiStrings.chip_details_smb_none))
                    }
                )
            }
        }
        val notes = buildList {
            if (d?.smbEnabled == false) add(rh.gs(UiStrings.chip_details_smb_off))
            if (d?.smbBlockedByMaxDelta == true) add(rh.gs(UiStrings.chip_details_smb_max_delta))
            if (d?.smbTooSoon == true) d.smbIntervalMinutes?.let { add(rh.gs(UiStrings.chip_details_smb_too_soon, it)) }
        }
        // The guard is checked only when the settings allowed SMB in this run
        val guard = if (d?.smbEnabled == true) d.minGuardBG?.let { g -> d.threshold?.let { th -> SmbGuard(source.bg(g), source.bg(th), allowed = d.smbBlockedByGuard != true) } } else null
        val smbRan = d?.maxBolus != null
        val chain = if (rt != null && smbRan) chain(rt.insulinReq, d, run.oapsProfile?.current_basal) else null
        val iob = rt?.IOB
        val maxIob = d?.maxIob
        val iobRoom = if (iob != null && maxIob != null && maxIob > 0.0) {
            val smb = given ?: 0.0
            val top = max(maxIob, iob + smb) * BAR_HEADROOM
            SmbIobRoom(
                iobEnd = fraction(max(iob, 0.0), 0.0, top),
                smbEnd = fraction(max(iob, 0.0) + smb, 0.0, top),
                maxIob = fraction(maxIob, 0.0, top),
                room = rh.gs(UiStrings.chip_details_room, source.insulinUnits(maxIob - iob)),
                description = rh.gs(UiStrings.a11y_smb_iob_room, source.insulinUnits(iob), source.insulinUnits(smb), source.insulinUnits(maxIob))
            )
        } else null
        val tempRate = run?.tempRate
        val tempDuration = run?.tempDuration
        val tempLine = if (given != null && run.tempSet && tempRate != null && tempDuration != null && !run.cancel)
            rh.gs(UiStrings.chip_details_smb_temp_line, source.rateUnits(tempRate), rh.gs(CoreUiStrings.format_mins, tempDuration))
        else ""
        return SmbDetailsUiState(
            lines = lines,
            prediction = rt?.let { tbrDetailsBuilder.prediction(it, run.time) },
            guard = guard,
            notes = notes,
            needed = if (rt != null && smbRan) tbrDetailsBuilder.needed(rt) else null,
            chain = chain,
            iobRoom = iobRoom,
            timeline = timeline(smbs, now),
            tempLine = tempLine,
            reason = if (chain == null || given == null) rt?.reason?.toString().orEmpty() else ""
        )
    }

    /** `insulinReq ÷ 2`, `min( half , maxBolus )`, floor to the pump step: the micro bolus line of `DetermineBasalSMB`. */
    private fun chain(insulinReq: Double?, d: RtDetails, currentBasal: Double?): SmbChain? {
        insulinReq ?: return null
        val maxBolus = d.maxBolus ?: return null
        val limited = d.microBolusUnrounded ?: return null
        val step = d.bolusIncrement?.takeIf { it > 0.0 } ?: return null
        val smb = d.microBolus ?: return null
        val minutes = d.smbMinutes ?: return null
        val df = source.decimalFormatter
        val half = insulinReq / 2
        val steps = (smb / step).roundToInt()
        // round(current basal × minutes ÷ 60, 1) = maxBolus. The basal is the algorithm's input: master only.
        val sourceLine = currentBasal?.let {
            source.rh.gs(
                if (d.smbUamMinutes == true) UiStrings.chip_details_max_smb_source_uam else UiStrings.chip_details_max_smb_source,
                df.to2Decimal(maxBolus), minutes, source.rateUnits(it)
            )
        }.orEmpty()
        return SmbChain(
            needed = df.to2Decimal(insulinReq),
            half = df.to2Decimal(half),
            maxSmb = df.to2Decimal(maxBolus),
            limited = df.to2Decimal(limited),
            cut = half > maxBolus,
            steps = steps.toString(),
            step = df.to2Decimal(step),
            smb = df.to2Decimal(smb),
            maxSmbSource = sourceLine,
            approx = df.to2Decimal(floor(round(limited, 2) / step + 1e-9) * step) != df.to2Decimal(smb)
        )
    }

    private fun timeline(smbs: List<Pair<Long, Double>>, now: Long): SmbTimeline? {
        if (smbs.isEmpty()) return null
        val start = now - T.hours(1).msecs()
        val (range, ticks) = niceRange(0.0, smbs.maxOf { it.second }, 2)
        val df = source.decimalFormatter
        return SmbTimeline(
            points = smbs.map { (t, u) -> ChartPoint(fraction(t.toDouble(), start.toDouble(), now.toDouble()), fraction(u, 0.0, range.endInclusive)) },
            xTicks = source.timeTicks(start, now, now, 1),
            yTicks = source.valueTicks(ticks, 0.0, range.endInclusive) { df.to1Decimal(it) },
            description = source.rh.gs(UiStrings.a11y_smb_timeline, smbs.size)
        )
    }

    companion object {

        private const val BAR_HEADROOM = 1.1
    }
}
