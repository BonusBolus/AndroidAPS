package app.aaps.plugins.automation.compose.actions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.Scene
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.scenes.SceneIconResolver
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.LOOK_OPACITY_DEFAULT
import app.aaps.core.ui.compose.LabeledSwitch
import app.aaps.core.ui.compose.LookColorPicker
import app.aaps.core.ui.compose.NumberInputRow
import app.aaps.core.ui.compose.lookColorOf
import app.aaps.core.ui.compose.navigation.color
import app.aaps.core.ui.compose.navigation.icon
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.toLookHex
import app.aaps.plugins.automation.AutomationStrings
import app.aaps.plugins.automation.actions.Action
import app.aaps.plugins.automation.actions.ActionAlarm
import app.aaps.plugins.automation.actions.ActionCarePortalEvent
import app.aaps.plugins.automation.actions.ActionDisableScene
import app.aaps.plugins.automation.actions.ActionEnableScene
import app.aaps.plugins.automation.actions.ActionNotification
import app.aaps.plugins.automation.actions.ActionProfileSwitch
import app.aaps.plugins.automation.actions.ActionProfileSwitchPercent
import app.aaps.plugins.automation.actions.ActionRunAutotune
import app.aaps.plugins.automation.actions.ActionRunScene
import app.aaps.plugins.automation.actions.ActionSMBChange
import app.aaps.plugins.automation.actions.ActionSMBMaxMinutesChangeBase
import app.aaps.plugins.automation.actions.ActionSendSMS
import app.aaps.plugins.automation.actions.ActionSettingsExport
import app.aaps.plugins.automation.actions.ActionSmoothingChange
import app.aaps.plugins.automation.actions.ActionStartTempTarget
import app.aaps.plugins.automation.actions.ActionStopScene
import app.aaps.plugins.automation.actions.BeltLook
import app.aaps.plugins.automation.compose.elements.AutomationDropdown
import app.aaps.plugins.automation.compose.elements.InputDropdownOnOffToggleEditor
import app.aaps.plugins.automation.compose.elements.InputStringEditor
import app.aaps.plugins.automation.compose.elements.InputWeekDayEditor
import app.aaps.plugins.automation.compose.elements.LabelWithElementRow
import app.aaps.plugins.automation.elements.InputCarePortalMenu
import app.aaps.plugins.automation.elements.InputPercent

@Composable
fun ActionEditor(
    action: Action,
    profileNames: List<String>,
    sceneOptions: List<Scene>,
    tick: Int = 0,
    onChange: () -> Unit,
    modifier: Modifier = Modifier
) {
    @Suppress("UNUSED_EXPRESSION") tick
    if (!action.hasDialog()) {
        // Actions with no user input — show a short description.
        Text(
            text = staticDescription(action),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.fillMaxWidth()
        )
        return
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when (action) {
            is ActionAlarm                -> ActionAlarmEditor(action, onChange)
            is ActionNotification         -> ActionNotificationEditor(action, tick, onChange)
            is ActionSendSMS              -> ActionSendSMSEditor(action, onChange)
            is ActionSettingsExport       -> ActionSettingsExportEditor(action, onChange)
            is ActionCarePortalEvent      -> ActionCarePortalEventEditor(action, tick, onChange)
            is ActionSMBChange            -> ActionSMBChangeEditor(action, tick, onChange)
            is ActionSmoothingChange      -> ActionSmoothingChangeEditor(action, tick, onChange)
            is ActionProfileSwitch        -> ActionProfileSwitchEditor(action, profileNames, tick, onChange)
            is ActionSMBMaxMinutesChangeBase -> ActionSMBMaxMinutesChangeEditor(action, tick, onChange)
            is ActionProfileSwitchPercent -> ActionProfileSwitchPercentEditor(action, tick, onChange)
            is ActionRunAutotune          -> ActionRunAutotuneEditor(action, profileNames, tick, onChange)
            is ActionStartTempTarget      -> ActionStartTempTargetEditor(action, tick, onChange)
            is ActionRunScene             -> ActionRunSceneEditor(action, sceneOptions, tick, onChange)
            is ActionEnableScene          -> ActionEnableSceneEditor(action, sceneOptions, tick, onChange)
            is ActionDisableScene         -> ActionDisableSceneEditor(action, sceneOptions, tick, onChange)
            is ActionStopScene            -> ActionStopSceneEditor(action, sceneOptions, tick, onChange)
            else                          -> Text(action::class.simpleName.orEmpty())
        }
    }
}

@Composable
private fun staticDescription(action: Action): String = action.shortDescription().ifEmpty { action::class.simpleName.orEmpty() }

// ---------- Individual editors ----------

@Composable
fun ActionAlarmEditor(a: ActionAlarm, onChange: () -> Unit) {
    InputStringEditor(
        value = a.text.value,
        onValueChange = { a.text.value = it; onChange() },
        label = stringResource(AutomationStrings.alarm_short)
    )
}

@Composable
fun ActionNotificationEditor(a: ActionNotification, tick: Int = 0, onChange: () -> Unit) {
    InputStringEditor(
        value = a.text.value,
        onValueChange = { a.text.value = it; onChange() },
        label = stringResource(AutomationStrings.message_short)
    )
    BeltLookEditor(a.look, withLook = true, ElementType.ANNOUNCEMENT, a.sceneIconResolver, tick, onChange)
}

@Composable
fun ActionSendSMSEditor(a: ActionSendSMS, onChange: () -> Unit) {
    InputStringEditor(
        value = a.text.value,
        onValueChange = { a.text.value = it; onChange() },
        label = stringResource(AutomationStrings.sendsmsactiontext)
    )
}

@Composable
fun ActionSettingsExportEditor(a: ActionSettingsExport, onChange: () -> Unit) {
    val textField = a.text
    InputStringEditor(
        value = textField.value,
        onValueChange = { textField.value = it; onChange() },
        label = stringResource(AutomationStrings.export_settings_short)
    )
}

@Composable
fun ActionCarePortalEventEditor(a: ActionCarePortalEvent, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    val options = InputCarePortalMenu.EventType.entries
    val labels = options.map { stringResource(it.stringRes) }
    AutomationDropdown(
        value = labels[options.indexOf(a.cpEvent.value)],
        options = labels,
        onValueChange = { picked ->
            val idx = labels.indexOf(picked)
            if (idx in options.indices) {
                a.cpEvent.value = options[idx]; onChange()
            }
        }
    )
    NumberInputRow(
        labelRef = CoreUiStrings.duration_label,
        value = a.duration.value.toDouble(),
        onValueChange = { a.duration.value = it.toInt(); onChange() },
        valueRange = 5.0..(24 * 60.0),
        step = 10.0,
        unitLabel = CoreUiStrings.units_min
    )
    InputStringEditor(
        value = a.note.value,
        onValueChange = { a.note.value = it; onChange() },
        label = stringResource(CoreUiStrings.notes_label)
    )
    // A cannula change keeps its own look, see ActionCarePortalEvent.doAction
    val withLook = a.cpEvent.value != InputCarePortalMenu.EventType.CANNULA_CHANGE
    BeltLookEditor(a.look, withLook, a.elementType(), a.sceneIconResolver, tick, onChange)
}

/** "Show in treatment bar", and below it the icon and colour of the event, unless [withLook] is false. */
@Composable
private fun BeltLookEditor(look: BeltLook, withLook: Boolean, type: ElementType, sceneIconResolver: SceneIconResolver, tick: Int, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    LabeledSwitch(
        label = stringResource(AutomationStrings.show_on_treatment_belt),
        checked = look.showOnBelt,
        onCheckedChange = { look.showOnBelt = it; onChange() }
    )
    if (!withLook) return
    Text(stringResource(AutomationStrings.look_section), style = MaterialTheme.typography.titleSmall)
    sceneIconResolver.LookIconPicker(look.icon, type.icon()) { look.icon = it; onChange() }
    LookColorPicker(
        color = lookColorOf(look.color),
        opacity = look.opacity,
        automaticColor = type.color(),
        onColorChange = { picked ->
            // The first colour starts with a lighter bar, unless the user already chose an opacity
            if (look.color == null && picked != null && look.opacity == 100) look.opacity = LOOK_OPACITY_DEFAULT
            look.color = picked?.toLookHex()
            onChange()
        },
        onOpacityChange = { look.opacity = it; onChange() }
    )
}

@Composable
fun ActionSMBChangeEditor(a: ActionSMBChange, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    LabelWithElementRow(textPre = stringResource(AutomationStrings.newSmbMode)) {
        InputDropdownOnOffToggleEditor(
            state = if (a.toggle) null else a.smbState.value,
            onValueChange = {
                a.toggle = it == null
                if (it != null) a.smbState.setValue(it)
                onChange()
            }
        )
    }
}

@Composable
fun ActionSmoothingChangeEditor(a: ActionSmoothingChange, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    val options = a.smoothingOptions()
    // Show the stored plugin only if it is still installed; otherwise the field
    // stays empty and the user must pick one.
    val selectedName = options.firstOrNull { it.pluginId == a.smoothingPlugin.value }?.name ?: ""
    AutomationDropdown(
        value = selectedName,
        options = options.map { it.name },
        onValueChange = { picked ->
            options.firstOrNull { it.name == picked }?.let {
                a.smoothingPlugin.value = it.pluginId
                onChange()
            }
        },
        label = stringResource(AutomationStrings.smoothing_label)
    )
}

@Composable
fun ActionSMBMaxMinutesChangeEditor(a: ActionSMBMaxMinutesChangeBase, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    NumberInputRow(
        labelRef = a.key.title,
        value = a.minutes.value.toDouble(),
        onValueChange = { a.minutes.value = it.toInt(); onChange() },
        valueRange = a.key.min.toDouble()..a.key.max.toDouble(),
        step = 5.0,
        unitLabel = CoreUiStrings.units_min
    )
}

@Composable
fun ActionProfileSwitchEditor(
    a: ActionProfileSwitch,
    profileNames: List<String>,
    tick: Int = 0,
    onChange: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION") tick
    // Show the stored value only if it still exists in the profile list;
    // otherwise render an empty field so the user must explicitly pick one.
    val displayValue = if (a.inputProfileName.value in profileNames) a.inputProfileName.value else ""
    AutomationDropdown(
        value = displayValue,
        options = profileNames,
        onValueChange = { a.inputProfileName.value = it; onChange() },
        label = stringResource(AutomationStrings.profilename)
    )
}

@Composable
fun ActionProfileSwitchPercentEditor(a: ActionProfileSwitchPercent, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    NumberInputRow(
        labelRef = CoreUiStrings.percent,
        value = a.pct.value,
        onValueChange = { a.pct.value = it; onChange() },
        valueRange = InputPercent.MIN..InputPercent.MAX,
        step = 5.0,
        unitLabel = CoreUiStrings.units_percent
    )
    ListItem(
        headlineContent = { Text(stringResource(AutomationStrings.permanent_switch)) },
        trailingContent = {
            Switch(
                checked = a.permanent,
                onCheckedChange = { a.permanent = it; onChange() }
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
    if (!a.permanent) {
        NumberInputRow(
            labelRef = CoreUiStrings.duration_label,
            value = a.duration.value.toDouble(),
            onValueChange = { a.duration.value = it.toInt(); onChange() },
            valueRange = ActionProfileSwitchPercent.MIN_DURATION_MINUTES.toDouble()..(24 * 60.0),
            step = 1.0,
            unitLabel = CoreUiStrings.units_min
        )
    }
}

@Composable
fun ActionRunAutotuneEditor(
    a: ActionRunAutotune,
    profileNames: List<String>,
    tick: Int = 0,
    onChange: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION") tick
    AutomationDropdown(
        value = a.inputProfileName.value.ifEmpty { profileNames.firstOrNull() ?: "" },
        options = profileNames,
        onValueChange = { a.inputProfileName.value = it; onChange() },
        label = stringResource(CoreUiStrings.autotune_select_profile)
    )
    NumberInputRow(
        labelRef = CoreUiStrings.autotune_tune_days,
        value = a.daysBack.value.toDouble(),
        onValueChange = { a.daysBack.value = it.toInt(); onChange() },
        valueRange = 1.0..30.0,
        step = 1.0,
        unitLabel = CoreUiStrings.units_days
    )
    InputWeekDayEditor(weekdays = a.days, onChange = onChange)
}


@Composable
fun ActionStartTempTargetEditor(a: ActionStartTempTarget, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    val isMmol = a.value.units == GlucoseUnit.MMOL
    NumberInputRow(
        labelRef = CoreUiStrings.temporary_target,
        value = a.value.value,
        onValueChange = { a.value.value = it; onChange() },
        valueRange = if (isMmol) Constants.TT_RANGE_MMOL else Constants.TT_RANGE_MGDL,
        step = if (isMmol) 0.1 else 1.0,
        decimalPlaces = if (isMmol) 1 else 0,
        unitLabel = if (isMmol) CoreUiStrings.units_mmol else CoreUiStrings.units_mgdl
    )
    NumberInputRow(
        labelRef = CoreUiStrings.duration_label,
        value = a.duration.value.toDouble(),
        onValueChange = { a.duration.value = it.toInt(); onChange() },
        valueRange = 5.0..(24 * 60.0),
        step = 10.0,
        unitLabel = CoreUiStrings.units_min
    )
}

/** [anyLabel] adds a first choice that gives an empty id, meaning any scene. */
@Composable
internal fun ScenePicker(
    selectedId: String,
    sceneOptions: List<Scene>,
    onPicked: (String) -> Unit,
    anyLabel: String? = null
) {
    // Disambiguate dropdown labels when scene names collide so picking is unambiguous.
    val nameCounts = sceneOptions.groupingBy { it.name }.eachCount()
    val labelById = sceneOptions.associate { scene ->
        val unique = (nameCounts[scene.name] ?: 0) <= 1
        scene.id to if (unique) scene.name else "${scene.name} (${scene.id.take(6)})"
    }
    val labels = listOfNotNull(anyLabel) + sceneOptions.map { labelById.getValue(it.id) }
    val selectedLabel = if (selectedId.isEmpty() && anyLabel != null) anyLabel else labelById[selectedId].orEmpty()
    AutomationDropdown(
        value = selectedLabel,
        options = labels,
        onValueChange = { pickedLabel ->
            if (pickedLabel == anyLabel) onPicked("")
            else labelById.entries.firstOrNull { it.value == pickedLabel }?.key?.let(onPicked)
        },
        label = stringResource(AutomationStrings.action_scene_label)
    )
}

@Composable
fun ActionRunSceneEditor(a: ActionRunScene, sceneOptions: List<Scene>, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    ScenePicker(
        selectedId = a.scene.value,
        sceneOptions = sceneOptions,
        onPicked = { a.scene.value = it; onChange() }
    )
    val guardLabels = ActionRunScene.Guard.entries.associateWith { stringResource(it.stringRes) }
    AutomationDropdown(
        value = guardLabels.getValue(a.guard),
        options = guardLabels.values.toList(),
        onValueChange = { pickedLabel ->
            guardLabels.entries.firstOrNull { it.value == pickedLabel }?.key?.let { a.guard = it; onChange() }
        },
        label = stringResource(AutomationStrings.action_run_scene_guard_label)
    )
}

@Composable
fun ActionEnableSceneEditor(a: ActionEnableScene, sceneOptions: List<Scene>, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    ScenePicker(
        selectedId = a.scene.value,
        sceneOptions = sceneOptions,
        onPicked = { a.scene.value = it; onChange() }
    )
}

@Composable
fun ActionDisableSceneEditor(a: ActionDisableScene, sceneOptions: List<Scene>, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    ScenePicker(
        selectedId = a.scene.value,
        sceneOptions = sceneOptions,
        onPicked = { a.scene.value = it; onChange() }
    )
}

@Composable
fun ActionStopSceneEditor(a: ActionStopScene, sceneOptions: List<Scene>, tick: Int = 0, onChange: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") tick
    ScenePicker(
        selectedId = a.scene.value,
        sceneOptions = sceneOptions,
        onPicked = { a.scene.value = it; onChange() },
        anyLabel = stringResource(AutomationStrings.trigger_scene_any)
    )
    val stopOnly = stringResource(AutomationStrings.action_stop_scene_option_stop_only)
    val withFollowUp = stringResource(AutomationStrings.action_stop_scene_option_follow_up)
    AutomationDropdown(
        value = if (a.runFollowUp) withFollowUp else stopOnly,
        options = listOf(stopOnly, withFollowUp),
        onValueChange = { a.runFollowUp = it == withFollowUp; onChange() },
        label = stringResource(AutomationStrings.action_stop_scene_follow_up_label)
    )
}
