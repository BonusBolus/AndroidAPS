package app.aaps.persistentNotification

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.Metric
import androidx.core.app.NotificationCompat.Metric.FixedFloat
import androidx.core.app.NotificationCompat.Metric.FixedInt
import androidx.core.app.NotificationCompat.MetricStyle
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.TrendArrow
import app.aaps.core.data.plugin.PluginType
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.db.ProcessedTbrEbData
import app.aaps.core.interfaces.insulin.ConcentrationHelper
import app.aaps.core.interfaces.iob.GlucoseStatusProvider
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.notifications.NotificationHolder
import app.aaps.core.interfaces.notifications.NotificationManager
import app.aaps.core.interfaces.nsclient.ProcessedDeviceStatusData
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.plugin.EnforcedState
import app.aaps.core.interfaces.plugin.PluginBase
import app.aaps.core.interfaces.plugin.PluginDescription
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.resources.ResourceHelper
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.collectResilient
import app.aaps.core.interfaces.rx.events.EventAutosensCalculationFinished
import app.aaps.core.interfaces.rx.events.EventInitializationChanged
import app.aaps.core.interfaces.rx.events.EventRefreshOverview
import app.aaps.core.interfaces.ui.IconsProvider
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.interfaces.utils.TrendCalculator
import app.aaps.core.interfaces.utils.fabric.FabricPrivacy
import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.StringKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.objects.extensions.apsAdjustedTargetMgdl
import app.aaps.core.objects.extensions.round
import app.aaps.core.ui.compose.leftToRightText
import app.aaps.core.ui.extensions.generateCOBString
import app.aaps.core.ui.extensions.toStringShort
import app.aaps.core.utils.DeferredForegroundStart
import app.aaps.plugins.main.R
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntKey
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.round
import kotlin.time.Duration.Companion.seconds
import android.app.NotificationManager as AndroidNotificationManager
import app.aaps.core.interfaces.R as InterfacesR
import app.aaps.core.ui.R as CoreUiR

@Suppress("PrivatePropertyName", "DEPRECATION")
// Registers itself into the every-build plugin bucket at order 0, replacing the @Binds @IntKey(0) in
// PersistentNotificationModule.
@ContributesIntoMap(AppScope::class, binding = binding<PluginBase>())
@IntKey(0)
@SingleIn(AppScope::class)
@Inject
class PersistentNotificationPlugin(
    aapsLogger: AAPSLogger,
    override val rh: ResourceHelper,
    private val profileFunction: ProfileFunction,
    private val profileUtil: ProfileUtil,
    private val fabricPrivacy: FabricPrivacy,
    private val activePlugins: ActivePlugin,
    private val iobCobCalculator: IobCobCalculator,
    private val processedTbrEbData: ProcessedTbrEbData,
    private val rxBus: RxBus,
    private val context: Context,
    private val notificationHolder: NotificationHolder,
    private val dummyServiceHelper: DummyServiceHelper,
    private val iconsProvider: IconsProvider,
    private val glucoseStatusProvider: GlucoseStatusProvider,
    private val config: Config,
    private val decimalFormatter: DecimalFormatter,
    private val ch: ConcentrationHelper,
    private val loop: Loop,
    private val persistenceLayer: PersistenceLayer,
    private val processedDeviceStatusData: ProcessedDeviceStatusData,
    private val dateUtil: DateUtil,
    private val trendCalculator: TrendCalculator,
    private val preferences: Preferences,
    private val detailedStatus: DetailedStatusRenderer,
    notificationManager: NotificationManager
) : PluginBase(
    PluginDescription()
        .mainType(PluginType.GENERAL)
        .pluginName(TextRef.AndroidRes(R.string.ongoingnotificaction))
        .enforce(EnforcedState.Enabled)
        .showInList { false }
        .description(TextRef.AndroidRes(R.string.description_persistent_notification)),
    aapsLogger, rh, notificationManager
) {

    // For Android Auto
    // Intents are not declared in manifest and not consumed, this is intentionally because actually we can't do anything with
    private val PACKAGE = "info.nightscout"
    private val READ_ACTION = "info.nightscout.androidaps.ACTION_MESSAGE_READ"
    private val REPLY_ACTION = "info.nightscout.androidaps.ACTION_MESSAGE_REPLY"
    private val CONVERSATION_ID = "conversation_id"
    private val EXTRA_VOICE_REPLY = "extra_voice_reply"
    // End Android auto

    // For Samsung Live Notifications / Now Bar
    private val SAMSUNG_MANUFACTURER = "samsung"

    // "android.ongoingActivityNoti.style" value for Samsung's "Standard" style (primary/secondary
    // text, no progress bar). This is the only style this plugin needs; Samsung also defines a
    // "Progress" style (2) and a "Custom" RemoteViews style, not used here.
    private val SAMSUNG_LIVE_UPDATE_STANDARD_STYLE = 1
    private val SAMSUNG_EXTRA_STYLE = "android.ongoingActivityNoti.style"
    private val SAMSUNG_EXTRA_PRIMARY_INFO = "android.ongoingActivityNoti.primaryInfo"
    private val SAMSUNG_EXTRA_SECONDARY_INFO = "android.ongoingActivityNoti.secondaryInfo"
    private val SAMSUNG_EXTRA_CHIP_ICON = "android.ongoingActivityNoti.chipIcon"

    // Keep the status bar chip text separate from the longer drawer and Now Bar texts.
    private val SAMSUNG_EXTRA_CHIP_EXPANDED_TEXT = "android.ongoingActivityNoti.chipExpandedText"
    private val SAMSUNG_EXTRA_NOWBAR_PRIMARY_INFO = "android.ongoingActivityNoti.nowbarPrimaryInfo"
    private val SAMSUNG_EXTRA_NOWBAR_SECONDARY_INFO = "android.ongoingActivityNoti.nowbarSecondaryInfo"
    // End Samsung Live Notifications / Now Bar

    private var scope: CoroutineScope? = null
    private val deferredStart = DeferredForegroundStart()
    private var lastAutoNotificationContent: String = ""

    /** The setting the user picks. */
    internal enum class StatusMode { CHIP, ICON, GRAPH_LOCKED, STANDARD }

    /** What the notification looks like at this moment. In [StatusMode.GRAPH_LOCKED] it depends on the lock state. */
    internal enum class Look {

        /** Live chip with the coloured text card. */
        CHIP_CARD,

        /** Live chip with a card of one line, and the graph as a second notification. */
        CHIP_MINIMAL,

        /** No chip: the glucose as status bar icon and the custom layout with the graph. */
        GRAPH,

        /** Like [GRAPH], with the content shown on the lock screen. */
        GRAPH_LOCK_SCREEN,

        /** The notification as AAPS shows it without the detailed status. */
        STANDARD
    }

    // Never throws: this runs in the screen receiver on the main thread, and a crash there stops the app
    // and the loop. An unknown value (for example from an imported or older setting) gives the standard look.
    private fun statusMode(): StatusMode {
        val mode = preferences.get(StringKey.NotificationStatusMode)
        return statusModeOf(mode) ?: StatusMode.STANDARD.also {
            aapsLogger.warn(LTag.CORE, "Unknown notification status mode: $mode, standard notification is used")
        }
    }

    // Lock screen handling adapted from nightscout/AndroidAPS pull request #5482 (AkiLetschne).
    // With the graph on the lock screen and the chip when unlocked, the notification must change when the
    // phone is locked or unlocked, not only on the next BG. Screen off, screen on and unlock are the moments
    // that can change it.
    private val screenEvents = Channel<Unit>(Channel.CONFLATED)
    private val notificationMutex = Mutex()
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (statusMode() != StatusMode.GRAPH_LOCKED) return
            screenEvents.trySend(Unit)
        }
    }

    // One-shot redraw for the moment the reading turns stale. Nothing else would redraw the strike-through
    // when no new reading comes in, because the notification is only updated on events.
    private var staleJob: Job? = null

    @OptIn(FlowPreview::class)
    override suspend fun onStart() {
        super.onStart()
        notificationHolder.createNotificationChannel()
        val newScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scope = newScope
        // Rare, and the first state matters: updated at once, without the debounce of the frequent events
        rxBus.toFlow(EventInitializationChanged::class)
            .collectResilient(newScope, aapsLogger, LTag.CORE, start = CoroutineStart.UNDISPATCHED) { triggerNotificationUpdate() }
        frequentUpdates(newScope)
            .collectResilient(newScope, aapsLogger, LTag.CORE) { triggerNotificationUpdate() }
        /// Android Auto - debounced to prevent rapid pop-ups
        // Flow's debounce means the same thing as Rx's: emit once the source has been quiet for the
        // period. UNDISPATCHED is not claimed here - merge subscribes to its sources in child
        // coroutines that are dispatched, so the window survives it. Harmless for this one: the worst
        // case is a notification refresh that a later event triggers anyway.
        merge(
            rxBus.toFlow(EventRefreshOverview::class).map { },
            rxBus.toFlow(EventInitializationChanged::class).map { },
            rxBus.toFlow(EventAutosensCalculationFinished::class).map { }
        )
            .debounce(10_000L)
            .collectResilient(newScope, aapsLogger, LTag.CORE) { triggerNotificationUpdate(includeAuto = true) }
        /// End Android Auto
        // The missing half of this plugin's own onStop, which stops DummyService. Until now the service
        // came back only when the next rxBus event reached triggerNotificationUpdate, so after a stop and
        // start the process sat without its foreground service for however long that took - and
        // DummyService is what keeps AAPS out of Android's background execution limits. Starting it here
        // is idempotent (startService on a running service is a no-op).
        startDummyService()
        screenEvents.receiveAsFlow()
            .collectResilient(newScope, aapsLogger, LTag.CORE) { updateNotification() }
        val screenStateFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        // USER_PRESENT comes from SystemUI's separate UID, so NOT_EXPORTED drops the unlock event.
        // All three actions are protected system broadcasts; ordinary apps cannot send them.
        ContextCompat.registerReceiver(context, screenStateReceiver, screenStateFilter, ContextCompat.RECEIVER_EXPORTED)
        // A change of the mode shows at once, not with the next reading
        preferences.observe(StringKey.NotificationStatusMode).drop(1)
            .collectResilient(newScope, aapsLogger, LTag.CORE) { updateNotification() }
        preferences.observe(BooleanKey.NotificationStatusDetailed).drop(1)
            .collectResilient(newScope, aapsLogger, LTag.CORE) { updateNotification() }
    }

    /**
     * Starts DummyService, at once when Android allows it from the background, otherwise as soon as
     * AAPS is on screen.
     *
     * At once matters. The process is often started in the background: after an update, or when
     * Android killed it and a CGM broadcast or a job brings it back. Until the foreground service runs,
     * Android may freeze the process, and the calculation and the loop then stop until the user opens
     * AAPS. With the battery optimisation exemption Android allows the start from the background. When
     * the exemption is missing, or Android refuses anyway, the start waits for the screen as before.
     */
    private fun startDummyService() {
        if (dummyServiceHelper.mayStartFromBackground(context))
            dummyServiceHelper.startService(context, onNotAllowed = ::startDummyServiceWhenOnScreen)
        else
            startDummyServiceWhenOnScreen()
    }

    private fun startDummyServiceWhenOnScreen() {
        deferredStart.start { dummyServiceHelper.startService(context) }
    }

    override suspend fun onStop() {
        try {
            context.unregisterReceiver(screenStateReceiver)
        } catch (_: IllegalArgumentException) {
            // Not registered
        }
        staleJob?.cancel()
        staleJob = null
        cancelGraphNotification()
        scope?.cancel()
        scope = null
        deferredStart.cancel()
        dummyServiceHelper.stopService(context)
        super.onStop()
    }

    /**
     * The frequent events, one update for a burst of them. After a BG the calculation finishes, often
     * twice, and the overview is refreshed several times within seconds. Every update reads the running
     * temporary basal from the database and calculates IOB, so it was done several times for one BG.
     *
     * The sources are subscribed here, undispatched, into a channel. `merge` would subscribe a moment
     * later in its own coroutines, and an event sent before that would be lost (see `collectResilient`).
     * The channel keeps the request until the debounce reads it.
     */
    @OptIn(FlowPreview::class)
    internal fun frequentUpdates(scope: CoroutineScope): Flow<Unit> {
        val requests = Channel<Unit>(Channel.CONFLATED)
        rxBus.toFlow(EventRefreshOverview::class)
            .collectResilient(scope, aapsLogger, LTag.CORE, start = CoroutineStart.UNDISPATCHED) { requests.trySend(Unit) }
        rxBus.toFlow(EventAutosensCalculationFinished::class)
            .collectResilient(scope, aapsLogger, LTag.CORE, start = CoroutineStart.UNDISPATCHED) { requests.trySend(Unit) }
        return requests.receiveAsFlow().debounce(UPDATE_DEBOUNCE)
    }

    // Called from the collectors, which already run in a coroutine: no runBlocking, which held an IO
    // thread for the whole update.
    private suspend fun triggerNotificationUpdate(includeAuto: Boolean = false) {
        updateNotification(includeAuto)
        startDummyService()
    }

    // Keeps an older, locked-screen update from overwriting the notification posted after unlocking.
    private suspend fun updateNotification(includeAuto: Boolean = false) = notificationMutex.withLock {
        updateNotificationContent(includeAuto)
    }

    private suspend fun updateNotificationContent(includeAuto: Boolean) {
        if (!config.appInitialized) return
        val pump = activePlugins.activePump
        var line1: String?
        var line1WithDelta: String?
        var line2: String? = null
        var line3: String? = null
        var bgStatusChipText: String? = null
        var bgMetric: Metric? = null
        var metricValue: Metric.MetricValue? = null
        var unreadConversationBuilder: NotificationCompat.CarExtender.UnreadConversation.Builder? = null
        if (profileFunction.isProfileValid("Notification")) {
            val lastBG = iobCobCalculator.ads.lastBg()
            val glucoseStatus = glucoseStatusProvider.glucoseStatusData
            val units = profileFunction.getUnits()
            if (lastBG != null) {
                bgStatusChipText = profileUtil.fromMgdlToStringInUnits(lastBG.recalculated)
                val fromMgdlToUnits = profileUtil.fromMgdlToUnits(lastBG.recalculated)
                metricValue = if (units == GlucoseUnit.MMOL) {
                    // Always one decimal. The default minimum is 0, which showed 9.0 as "9" (#5240).
                    FixedFloat(
                        fromMgdlToUnits.round(1).toFloat(),
                        null, // unit
                        1, // min fraction digits
                        1 // max fraction digits
                    )
                } else {
                    // Rounded half-even, as the text of the same notification (bgStatusChipText). toInt() cut
                    // the decimals off, and 121.8 showed as 121 next to "122" (#5639)
                    FixedInt(
                        round(fromMgdlToUnits).toInt(),
                        null // unit
                    )
                }
                // Show an arrow only when there really is one. This used to fall back to FLAT,
                // which told the user the glucose was stable whenever the trend was simply not
                // known yet - for example right after a start, with fewer than two readings.
                // NONE and the two triples have no glyph in TrendArrow.symbol, only the
                // placeholders "??" and "X", so they are dropped rather than printed.
                val trendSymbol = trendCalculator.getTrendArrow(iobCobCalculator.ads)
                    ?.takeIf { it != TrendArrow.NONE && it != TrendArrow.TRIPLE_UP && it != TrendArrow.TRIPLE_DOWN }
                    ?.symbol
                line1 = bgStatusChipText + (trendSymbol?.let { " $it" } ?: "")
                line1WithDelta = bgStatusChipText + (trendSymbol?.let { " $it" } ?: "")
                if (glucoseStatus != null) {
                    val delta = leftToRightText(profileUtil.fromMgdlToSignedStringInUnits(glucoseStatus.delta))
                    line1 += " $delta"
                    line1WithDelta += " $delta"
                } else {
                    line1 += " " + rh.gs(R.string.old_data)
                }
            } else {
                line1 = rh.gs(CoreUiR.string.missed_bg_readings)
                line1WithDelta = rh.gs(CoreUiR.string.missed_bg_readings)
            }
            val activeTemp = processedTbrEbData.getTempBasalIncludingConvertedExtended(System.currentTimeMillis())
            line1 += if (activeTemp != null) {
                " • " + activeTemp.toStringShort(rh) + " "
            } else {
                " • " + rh.gs(CoreUiR.string.pump_base_basal_rate, ch.fromPump(pump.baseBasalRate)) + " "
            }
            val profileName = profileFunction.getProfileName()
            //IOB
            val bolusIob = iobCobCalculator.calculateIobFromBolus().round()
            val basalIob = iobCobCalculator.calculateIobFromTempBasalsIncludingConvertedExtended().round()
            val cobInfo = iobCobCalculator.getCobInfo("PersistentNotificationPlugin")
            val iobText = rh.gs(CoreUiR.string.value_with_unit, rh.gs(CoreUiR.string.treatments_iob_label_string), rh.gs(R.string.notification_iob_short, bolusIob.iob + basalIob.basaliob))
            val cobText = rh.gs(InterfacesR.string.confirmation_line, rh.gs(CoreUiR.string.cob), cobInfo.generateCOBString(decimalFormatter))
            line2 = "$iobText • $cobText"
            metricValue?.let {
                bgMetric = Metric(
                    it,
                    line2,
                )
            }
            line3 = profileName
            /// For Android Auto
            // Only the Auto pass uses this. The phone pass built it every time and threw it away (#5246).
            if (includeAuto) {
                val msgReadIntent = Intent()
                    .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                    .setAction(READ_ACTION)
                    .putExtra(CONVERSATION_ID, notificationHolder.notificationID)
                    .setPackage(PACKAGE)
                val msgReadPendingIntent = PendingIntent.getBroadcast(
                    context,
                    notificationHolder.notificationID,
                    msgReadIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val msgReplyIntent = Intent()
                    .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                    .setAction(REPLY_ACTION)
                    .putExtra(CONVERSATION_ID, notificationHolder.notificationID)
                    .setPackage(PACKAGE)
                val msgReplyPendingIntent = PendingIntent.getBroadcast(
                    context,
                    notificationHolder.notificationID,
                    msgReplyIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                // Build a RemoteInput for receiving voice input from devices
                val remoteInput = RemoteInput.Builder(EXTRA_VOICE_REPLY).build()
                // Build Android Auto message: IOB • COB • Target • Profile
                var aaTarget = ""
                val tempTarget = persistenceLayer.getTemporaryTargetActiveAt(dateUtil.now())
                if (tempTarget != null) {
                    // A target without an end (a scene without a duration) shows no remaining time, like the overview chip.
                    val range = profileUtil.toTargetRangeString(tempTarget.lowTarget, tempTarget.highTarget, GlucoseUnit.MGDL, units)
                    aaTarget = if (tempTarget.hasEnd) rh.gs(InterfacesR.string.value_with_detail, range, dateUtil.untilString(tempTarget.end, rh, withParentheses = false))
                    else range
                } else {
                    profileFunction.getProfile()?.let { profile ->
                        val adjustedTarget = profile.apsAdjustedTargetMgdl(loop, config, processedDeviceStatusData, dateUtil.now())
                        aaTarget = if (adjustedTarget != null) {
                            profileUtil.toTargetRangeString(adjustedTarget, adjustedTarget, GlucoseUnit.MGDL, units)
                        } else {
                            profileUtil.toTargetRangeString(profile.getTargetLowMgdl(), profile.getTargetHighMgdl(), GlucoseUnit.MGDL, units)
                        }
                    }
                }
                val aaMsg = rh.gs(InterfacesR.string.format_insulin_units, bolusIob.iob + basalIob.basaliob) +
                    " • " + cobInfo.generateCOBString(decimalFormatter) +
                    " • " + aaTarget +
                    " • " + profileName
                unreadConversationBuilder = NotificationCompat.CarExtender.UnreadConversation.Builder(rh.gs(config.appName))
                    .setLatestTimestamp(System.currentTimeMillis())
                    .setReadPendingIntent(msgReadPendingIntent)
                    .setReplyAction(msgReplyPendingIntent, remoteInput)
                unreadConversationBuilder.addMessage(aaMsg)
            }
            /// End Android Auto
        } else {
            line1 = rh.gs(CoreUiR.string.no_profile_set)
            line1WithDelta = rh.gs(CoreUiR.string.no_profile_set)
        }
        val content = "$line1|$line2|$line3"
        if (includeAuto && content == lastAutoNotificationContent) return
        if (includeAuto) lastAutoNotificationContent = content
        // Android allows no custom views in a promoted (live chip) notification, so there the card is a styled
        // text and the graph is left out. Without the chip the custom layout with the graph is used.
        val wantedLook = lookFor(statusMode(), isPhoneLocked())
        // Beside the small chip the graph goes into a second notification, so it is needed there too.
        val status = if (wantedLook == Look.STANDARD) null
        else orNullOnError("build the detailed status") {
            detailedStatus.build(
                withGraph = wantedLook == Look.GRAPH || wantedLook == Look.GRAPH_LOCK_SCREEN || wantedLook == Look.CHIP_MINIMAL,
                detailed = preferences.get(BooleanKey.NotificationStatusDetailed)
            )
        }
        // Without a detailed status (no reading, no profile or an error) the plain notification is shown, so the
        // glucose, IOB and profile are always posted.
        val look = if (status == null) Look.STANDARD else wantedLook
        val builder = NotificationCompat.Builder(context, notificationHolder.channelID)
        builder.setOngoing(true)
        when (look) {
            Look.CHIP_CARD, Look.STANDARD      -> applyLiveUpdate(
                builder = builder,
                bgStatusChipText = bgStatusChipText,
                line1 = line1,
                line1WithDelta = line1WithDelta,
                bgMetric = bgMetric,
                line2 = line2,
                line3 = line3
            )
            // No MetricStyle and no second line: the card must stay one line, the graph notification has the rest.
            Look.CHIP_MINIMAL                  -> applyLiveUpdate(
                builder = builder,
                bgStatusChipText = bgStatusChipText,
                line1 = line1WithDelta,
                line1WithDelta = line1WithDelta,
                bgMetric = null,
                line2 = null,
                line3 = null
            )
            Look.GRAPH, Look.GRAPH_LOCK_SCREEN -> Unit
        }
        builder.setOnlyAlertOnce(true)
        builder.setCategory(NotificationCompat.CATEGORY_STATUS)
        builder.setContentTitle(line1)
        if (line2 != null) builder.setContentText(line2)
        if (line3 != null) builder.setSubText(line3)
        val usesMetricStyle = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN && bgMetric != null
        if (orNullOnError("draw the detailed status") { applyStatusContent(builder, status, look, usesMetricStyle) } == null) {
            // Drawing failed half way: remove what was set for the custom look and post the plain notification.
            builder.setStyle(null)
            builder.setCustomContentView(null)
            builder.setCustomBigContentView(null)
            builder.setContentTitle(line1)
            builder.setContentText(line2)
            builder.setSubText(line3)
            applyStatusContent(builder, null, Look.STANDARD, usesMetricStyle)
        }
        /// Android Auto
        if (includeAuto && unreadConversationBuilder != null) {
            builder.extend(
                NotificationCompat.CarExtender()
                    .setLargeIcon(BitmapFactory.decodeResource(context.resources, iconsProvider.getIcon()))
                    .setUnreadConversation(unreadConversationBuilder.build())
            )
        }
        /// End Android Auto
        builder.setContentIntent(notificationHolder.openAppIntent())
        val mNotificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as AndroidNotificationManager
        val notification = builder.build()
        mNotificationManager.notify(notificationHolder.notificationID, notification)
        notificationHolder.notification = notification
    }

    private fun applyStatusContent(
        builder: NotificationCompat.Builder,
        status: DetailedStatusRenderer.Status?,
        look: Look,
        usesMetricStyle: Boolean
    ) {
        staleJob?.cancel()
        staleJob = null
        if (look != Look.CHIP_MINIMAL || status == null) cancelGraphNotification()
        if (status == null) {
            builder.setSmallIcon(iconsProvider.getNotificationIcon())
            return
        }
        if (!status.isStale) {
            val delayMs = DetailedStatusRenderer.STALE_AFTER_MS - (dateUtil.now() - status.readingTimestamp) + 1_000L
            staleJob = scope?.launch {
                delay(delayMs)
                // Drop the reference first: the update below cancels staleJob, which would be this very job.
                staleJob = null
                // A throw here would crash the app: this job has no other handler.
                orNullOnError("redraw the stale reading") { updateNotification() }
            }
        }
        when (look) {
            Look.CHIP_CARD                     -> {
                // The chip shows the AAPS icon with the glucose beside it.
                builder.setSmallIcon(iconsProvider.getNotificationIcon())
                // Glucose | profile • scene. The temp basal is left out of the chip.
                builder.setContentTitle(detailedStatus.title(status, withProfile = true))
                builder.setContentText(status.cardValues)
                // The card shows the profile, so the sub text would only repeat it.
                builder.setSubText(null)
                // MetricStyle (Android 17) replaces the style, so the card has no place there.
                if (!usesMetricStyle) builder.setStyle(NotificationCompat.BigTextStyle().bigText(detailedStatus.card(status)))
            }

            Look.CHIP_MINIMAL                  -> {
                // Android needs a title to show the chip, so the card keeps one line: the glucose.
                builder.setSmallIcon(iconsProvider.getNotificationIcon())
                builder.setContentTitle(detailedStatus.title(status, withProfile = false))
                builder.setContentText(null)
                builder.setSubText(null)
                postGraphNotification(status)
            }

            Look.GRAPH, Look.GRAPH_LOCK_SCREEN -> {
                builder.setSmallIcon(BgNotificationIcon.create(status.bgText, strikeThrough = status.isStale))
                val view = detailedStatus.remoteViews(status)
                builder.setStyle(NotificationCompat.DecoratedCustomViewStyle())
                builder.setCustomContentView(view)
                builder.setCustomBigContentView(view)
                // The header row: AAPS • profile | scene
                builder.setSubText(status.header)
                if (look == Look.GRAPH_LOCK_SCREEN) builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            }

            Look.STANDARD                      -> builder.setSmallIcon(iconsProvider.getNotificationIcon())
        }
    }

    /**
     * The graph beside the small chip. A promoted notification may not have a custom view, so the graph needs a
     * notification of its own. It is not the foreground service notification, so Android 14 and newer let the user
     * swipe it away. It then comes back with the next update.
     */
    private fun postGraphNotification(status: DetailedStatusRenderer.Status) {
        val view = detailedStatus.remoteViews(status)
        val notification = NotificationCompat.Builder(context, notificationHolder.channelID)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            // The chip already shows the glucose, so the status bar does not get a second glucose icon.
            .setSmallIcon(iconsProvider.getNotificationIcon())
            .setContentTitle(status.bgText)
            .setSubText(status.header)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(view)
            .setCustomBigContentView(view)
            .setContentIntent(notificationHolder.openAppIntent())
            .build()
        androidNotificationManager().notify(GRAPH_NOTIFICATION_ID, notification)
    }

    private fun cancelGraphNotification() {
        androidNotificationManager().cancel(GRAPH_NOTIFICATION_ID)
    }

    private fun androidNotificationManager(): AndroidNotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as AndroidNotificationManager

    /**
     * True when the screen is off or the lock screen is shown. The screen off counts as locked, because
     * Android may lock only some seconds after the screen goes off, and the chip must be ready when the
     * user looks at the lock screen. Adapted from nightscout/AndroidAPS pull request #5482.
     */
    /**
     * Runs [block] and returns null when it throws, after logging the error. Cancellation is passed on.
     * The notification keeps the foreground service, and with it the loop, alive: a failed redraw must not
     * crash the app.
     */
    private inline fun <T> orNullOnError(what: String, block: () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            aapsLogger.error(LTag.CORE, "Notification: could not $what", e)
            null
        }

    private fun isPhoneLocked(): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return !powerManager.isInteractive || keyguardManager.isKeyguardLocked
    }

    private fun applyLiveUpdate(
        builder: NotificationCompat.Builder,
        bgStatusChipText: String?,
        line1: String?,
        line1WithDelta: String?,
        bgMetric: Metric?,
        line2: String?,
        line3: String?
    ) {
        // Samsung's own system UI (One UI 7+) does not render the standard Android promoted
        // notification below - it shows the lock-screen "Now Bar" and drawer "Live Notifications"
        // through its own proprietary extras, so that needs to be applied separately and does not
        // depend on the Android version gating below.
        applySamsungLiveUpdate(builder, bgStatusChipText, line1, line1WithDelta, line2, line3)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        builder.setRequestPromotedOngoing(true)
        if (!bgStatusChipText.isNullOrBlank()) {
            builder.setShortCriticalText(bgStatusChipText)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN && bgMetric != null) {
            builder.setStyle(
                MetricStyle()
                    .addMetric(bgMetric)
                    .setCriticalMetric(0)
            )
        }
    }

    // Samsung Live Notifications / Now Bar (One UI 7+) are driven by this notification extras
    // bundle plus the "com.samsung.android.support.ongoing_activity" manifest meta-data, not by
    // NotificationCompat#setRequestPromotedOngoing(). Harmless on non-Samsung devices, but
    // restricted to Samsung so no unused extras are attached elsewhere.
    //
    // Once these extras are present One UI draws the notification from them and no longer shows
    // the title, text and sub text set on the builder. So the drawer fields must carry everything
    // those three lines carry - see samsungLiveTexts.
    private fun applySamsungLiveUpdate(
        builder: NotificationCompat.Builder,
        bgStatusChipText: String?,
        line1: String?,
        line1WithDelta: String?,
        line2: String?,
        line3: String?
    ) {
        if (!Build.MANUFACTURER.equals(SAMSUNG_MANUFACTURER, ignoreCase = true)) return
        val texts = samsungLiveTexts(line1, line1WithDelta, line2, line3, bgStatusChipText) ?: return
        val extras = bundleOf(
            SAMSUNG_EXTRA_STYLE to SAMSUNG_LIVE_UPDATE_STANDARD_STYLE,
            SAMSUNG_EXTRA_PRIMARY_INFO to texts.primary,
            SAMSUNG_EXTRA_NOWBAR_PRIMARY_INFO to texts.nowBarPrimary,
            SAMSUNG_EXTRA_CHIP_ICON to Icon.createWithResource(context, iconsProvider.getNotificationIcon())
        )
        texts.chipText?.let { extras.putString(SAMSUNG_EXTRA_CHIP_EXPANDED_TEXT, it) }
        texts.secondary?.let { extras.putString(SAMSUNG_EXTRA_SECONDARY_INFO, it) }
        texts.nowBarSecondary?.let { extras.putString(SAMSUNG_EXTRA_NOWBAR_SECONDARY_INFO, it) }
        builder.addExtras(extras)
    }

    private fun Double.round(decimals: Int): Double {
        var multiplier = 1.0
        repeat(decimals) { multiplier *= 10 }
        return round(this * multiplier) / multiplier
    }

    /** The texts One UI shows in the drawer, Now Bar and status bar chip. */
    internal data class SamsungLiveTexts(
        val primary: String,
        val secondary: String?,
        val nowBarPrimary: String,
        val nowBarSecondary: String?,
        val chipText: String?
    )

    internal companion object {

        /** The stored setting as a mode. Null for a value no build knows. */
        fun statusModeOf(value: String): StatusMode? = when (value) {
            "chip"         -> StatusMode.CHIP
            "icon"         -> StatusMode.ICON
            "graph_locked" -> StatusMode.GRAPH_LOCKED
            "standard"     -> StatusMode.STANDARD
            // A mode of a test build that no longer exists. It was a live chip, so it stays one.
            "chip_locked"  -> StatusMode.CHIP
            else           -> null
        }

        /** What the notification looks like for [mode]. Only [StatusMode.GRAPH_LOCKED] depends on the lock state. */
        fun lookFor(mode: StatusMode, phoneLocked: Boolean): Look = when (mode) {
            StatusMode.CHIP         -> Look.CHIP_CARD
            StatusMode.ICON         -> Look.GRAPH
            StatusMode.GRAPH_LOCKED -> if (phoneLocked) Look.GRAPH_LOCK_SCREEN else Look.CHIP_MINIMAL
            StatusMode.STANDARD     -> Look.STANDARD
        }

        /** The second notification with the graph, beside the small chip. Not used by any other notification. */
        const val GRAPH_NOTIFICATION_ID = 4740

        /** Short, so the notification shows a new BG at once, but long enough for one BG's burst. */
        val UPDATE_DEBOUNCE = 1.seconds

        /**
         * Splits the notification content between the drawer and the Now Bar on a Samsung phone.
         *
         * The drawer has room and replaces the normal notification, so it gets all of it: [line1]
         * (BG, delta and the basal rate or temp basal) with [line3] (the profile name) on the first
         * row, and [line2] (IOB and COB) on the second. One UI has no header or sub text field,
         * which is where the profile name was shown before, so the first row is the closest place.
         * The Now Bar gets [line1WithDelta] (no basal or profile). The status bar chip gets only
         * [bgStatusChipText], since the longer Now Bar text may not fit. The parts are joined with
         * the same bullet the lines themselves use.
         *
         * @return null when there is nothing to show
         */
        fun samsungLiveTexts(line1: String?, line1WithDelta: String?, line2: String?, line3: String?, bgStatusChipText: String?): SamsungLiveTexts? {
            val nowBarPrimary = line1WithDelta?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
            val fullLine1 = line1?.trim().takeUnless { it.isNullOrEmpty() } ?: nowBarPrimary
            val profile = line3?.trim().takeUnless { it.isNullOrEmpty() }
            val primary = if (profile != null) "$fullLine1 • $profile" else fullLine1
            return SamsungLiveTexts(
                primary = primary,
                secondary = line2,
                nowBarPrimary = nowBarPrimary,
                nowBarSecondary = line2,
                chipText = bgStatusChipText?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
    }
}
