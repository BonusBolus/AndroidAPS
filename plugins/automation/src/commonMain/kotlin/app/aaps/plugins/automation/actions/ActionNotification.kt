package app.aaps.plugins.automation.actions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import app.aaps.core.data.model.TE
import app.aaps.core.data.ue.Sources
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.notifications.NotificationId
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.overview.TherapyEventLooks
import app.aaps.core.interfaces.pump.PumpEnactResult
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.events.EventRefreshOverview
import app.aaps.core.interfaces.scenes.SceneIconResolver
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.objects.extensions.asAnnouncement
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.utils.lenientString
import app.aaps.plugins.automation.AutomationStrings
import app.aaps.plugins.automation.elements.InputString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class ActionNotification(
    aapsLogger: AAPSLogger,
    rh: TextResolver,
    pumpEnactResultProvider: () -> PumpEnactResult,
    private val rxBus: RxBus,
    private val notificationManager: NotificationManager,
    private val persistenceLayer: PersistenceLayer,
    private val dateUtil: DateUtil,
    private val therapyEventLooks: TherapyEventLooks,
    /** For the icon choice in the editor. */
    val sceneIconResolver: SceneIconResolver
) : Action(aapsLogger, rh, pumpEnactResultProvider) {


    var text = InputString()
    val look = BeltLook()

    override fun friendlyName(): TextRef = CoreUiStrings.notification
    override fun shortDescription(): String = rh.gs(AutomationStrings.notification_message, text.value)
    override fun composeIcon() = Icons.Filled.Notifications
    override fun elementType() = ElementType.ANNOUNCEMENT

    override suspend fun doAction(): PumpEnactResult {
        notificationManager.post(NotificationId.AUTOMATION_MESSAGE, text.value)
        val eventTime = dateUtil.now()
        look.store(therapyEventLooks, eventTime, ruleId, title, visual = true, aapsLogger)
        persistenceLayer.insertPumpTherapyEventIfNewByTimestamp(
            // The look is found by the event time, so the event must carry exactly that time
            therapyEvent = TE.asAnnouncement(text.value).apply { timestamp = eventTime },
            timestamp = eventTime,
            action = app.aaps.core.data.ue.Action.TREATMENT,
            source = Sources.Automation,
            note = text.value,
            listValues = listOf()
        )
        rxBus.send(EventRefreshOverview("ActionNotification"))
        return pumpEnactResultProvider().success(true).comment(CoreUiStrings.ok)
    }

    override fun toJSON(): String =
        buildJsonObject {
            put("type", this@ActionNotification::class.simpleName)
            put(
                "data", buildJsonObject {
                    put("text", text.value)
                    look.putInto(this)
                }
            )
        }.toString()

    override fun fromJSON(data: String): Action {
        val o = jsonOf(data)
        text.value = o.lenientString("text", "")
        look.readFrom(o)
        return this
    }

    override fun hasDialog(): Boolean = true

    override fun isValid(): Boolean = text.value.isNotEmpty()
}