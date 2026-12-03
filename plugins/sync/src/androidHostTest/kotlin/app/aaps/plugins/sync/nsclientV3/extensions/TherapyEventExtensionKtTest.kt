package app.aaps.plugins.sync.nsclientV3.extensions

import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.IDs
import app.aaps.core.data.model.TE
import app.aaps.core.data.pump.defs.PumpType
import app.aaps.core.interfaces.overview.TherapyEventLook
import app.aaps.core.nssdk.localmodel.treatment.NSTherapyEvent
import app.aaps.core.nssdk.mapper.convertToRemoteAndBack
import app.aaps.plugins.sync.extensions.contentEqualsTo
import app.aaps.shared.tests.TestBaseWithProfile
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

@Suppress("SpellCheckingInspection")
internal class TherapyEventExtensionKtTest : TestBaseWithProfile() {

    private val note = TE(timestamp = 10000, type = TE.Type.NOTE, glucoseUnit = GlucoseUnit.MGDL)

    @Test
    fun aLookThatChangesTheDrawingGoesToNightscout() {
        val look = TherapyEventLook(color = "#2E7D32", opacity = 45, icon = "bike", source = TherapyEventLook.SOURCE_SCENE, id = "s1", name = "Sport")
        assertThat(note.toNSTherapyEvent(look).aapsLook).isEqualTo(NSTherapyEvent.Look("#2E7D32", 45, "bike", "scene", "s1", "Sport"))
    }

    /** Hidden only matters on this phone, so it does not go to Nightscout. Nor does no look at all. */
    @Test
    fun noLookOrHiddenOnlyStaysOffNightscout() {
        assertThat(note.toNSTherapyEvent().aapsLook).isNull()
        assertThat(note.toNSTherapyEvent(TherapyEventLook(hidden = true)).aapsLook).isNull()
    }

    @Test
    fun toTherapyEvent() {
        var therapyEvent = TE(
            timestamp = 10000,
            isValid = true,
            type = TE.Type.ANNOUNCEMENT,
            note = "ccccc",
            enteredBy = "dddd",
            glucose = 101.0,
            glucoseType = TE.MeterType.FINGER,
            glucoseUnit = GlucoseUnit.MGDL,
            duration = 3600000,
            ids = IDs(
                nightscoutId = "nightscoutId",
                pumpId = 11000,
                pumpType = PumpType.DANA_I,
                pumpSerial = "bbbb"
            )
        )

        var therapyEvent2 = (therapyEvent.toNSTherapyEvent().convertToRemoteAndBack() as NSTherapyEvent).toTherapyEvent()
        assertThat(therapyEvent.contentEqualsTo(therapyEvent2)).isTrue()
        assertThat(therapyEvent.ids.contentEqualsTo(therapyEvent2.ids)).isTrue()


        therapyEvent = TE(
            timestamp = 10000,
            isValid = true,
            type = TE.Type.QUESTION,
            note = null,
            enteredBy = null,
            glucose = null,
            glucoseType = null,
            glucoseUnit = GlucoseUnit.MMOL,
            duration = 30000,
            ids = IDs(
                nightscoutId = "nightscoutId",
                pumpId = 11000,
                pumpType = PumpType.DANA_I,
                pumpSerial = "bbbb"
            )
        )

        therapyEvent2 = (therapyEvent.toNSTherapyEvent().convertToRemoteAndBack() as NSTherapyEvent).toTherapyEvent()
        assertThat(therapyEvent.contentEqualsTo(therapyEvent2)).isTrue()
        assertThat(therapyEvent.ids.contentEqualsTo(therapyEvent2.ids)).isTrue()

        therapyEvent = TE(
            timestamp = 10000,
            isValid = true,
            type = TE.Type.NOTE,
            note = "qqqq",
            enteredBy = null,
            glucose = 10.0,
            glucoseType = null,
            glucoseUnit = GlucoseUnit.MGDL,
            duration = 0,
            ids = IDs(
                nightscoutId = "nightscoutId",
                pumpId = 11000,
                pumpType = PumpType.DANA_I,
                pumpSerial = "bbbb"
            )
        )

        therapyEvent2 = (therapyEvent.toNSTherapyEvent().convertToRemoteAndBack() as NSTherapyEvent).toTherapyEvent()
        assertThat(therapyEvent.contentEqualsTo(therapyEvent2)).isTrue()
        assertThat(therapyEvent.ids.contentEqualsTo(therapyEvent2.ids)).isTrue()
    }
}
