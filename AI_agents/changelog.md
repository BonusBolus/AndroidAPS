## UI

- Overview chips: a detail dialog for each chip that shows how its value is made: autosens (tap),
  variable ISF and average ISF for calculator and carbs (tap), target (long press; short press still opens
  temp targets), IOB, temp basal and COB (tap). Bars, equations with the values the loop really used, and
  graphs (24 h ISF, ratio and target, IOB split, predictions with popups, basal, COB deviations and absorption).
- Algorithm: determine_basal, dynamic ISF and oref1 autosens store the values they already compute for these
  dialogs (RtDetails, AutosensResult). Display only: no calculation changed.
- SMB chip dialog: under the status text and the Enable SMB switch, the SMB details: predictions, guard,
  insulin needed, half, max SMB, pump step, max IOB room and the SMBs of the last hour.
- SMB and temp basal dialogs: a state box that says what the loop did and why (SMB allowed, blocked, off or
  not reached; the temp basal path). The temp basal shows the rate without SMB and with SMB side by side.
  The prediction chart marks eventual, lowest and lowest after the start time, and explains Pred ↓.
- Chip dialogs: one ISF style on all screens (variable: arrow and italic, average: wizard icon and bold, profile:
  profile icon). The value that the next step uses gets a faint green box. The SMB dialog shows how dev, the
  lowest BG and the low limit are made as bars, and has a check, cross or yellow mark at max IOB. The temp basal
  dialog shows IOB as a bar, the route as a blue line, the steps a temp may have in a grey block, and the rate
  charts in U/h too. The variable ISF arrow points up or down as on the chip.
- Chip dialogs: the numbers now follow the algorithm in the edge cases (rate without SMB, the sign of With SMB,
  max IOB with negative IOB, the not given part, the guard text, markers that are not on the drawn line).
  Clearer look: green only when an SMB was given, limits in a neutral colour, red only for stops, the state box
  at the top, a triangle for the lowest value after start, and short notes for the guard and negative IOB.
- Colours, app-wide: IOB, bolus, SMB and basal each have their own blue. In the chip dialogs SMB and basal are
  a little lighter. Grey for values not used, stripes for values below 0.
- SMB dialog: the checks in the order of the code (① settings … ⑦ SMB interval) with a decision line where the
  run decided; steps after it are grey. Fixed scales for the SMB bars (with pump steps) and two max IOB bars.
- Temp basal dialog: state box, predictions, then steps ① low BG guard … ⑥ running temp. The route the loop
  used is bold, the other grey and crossed out. A strip shows the new temp over the next 2 h, then the decision
  line and the basal chart.
- Prediction chart: values below 2.5 mmol/L go into a strip at the bottom, a Full range toggle shows the
  curves before the algorithm cut them, marks nest by size, and close marks in the strip are joined with a count.
- SMB and temp basal dialogs, data first: no written or numbered checks any more. The data shows each check;
  a full-width decision line with a short text ("SMB blocked") goes where the run decided, the state box comes
  right under it, and all data after it is faded. One "BG checks" block for both dialogs: the guard line (guard
  block in the colours of its lines, low and min BG, eventual BG with a lane from min BG to eventual, green or
  red) and the delta rows in their own purple (max delta against 20 % of BG; min delta against expected when
  SMB is not on).
- SMB dialog: needed, then one max IOB bar (zoomed, "Full range" toggle), then the funnel: grey when no SMB was
  given (the sum as it would have been), needed below 0 striped with the next bars empty in red. The SMB
  interval bar is always shown, grey when it did not hold the SMB back.
- Temp basal dialog: profile bar grey, max basal label above its line, one zero line, 2 × needed in two
  blocks, the With SMB route with its hold back sums. A route that did not run is an empty grey bar. The basal
  chart now runs from 3 h ago to 2 h ahead and replaces the result strip.
- Prediction chart: compact Full range toggle, the key shows only the arrows, low and target only their values,
  and a marker popup starts with "COB ↓ 6.9" in the line colour.
- Bars: an empty part is not drawn any more (its border showed as a thin stub).
- COB dialog: meals with 0 g left now count as absorbed, so the "show absorbed" toggle works and hides them
  from the chart and the bars. Meal markers in the COB chart. Part hours as a time range. Min carb impact is
  "MCI" everywhere, in a new readable colour. The Abs & dev popup has an Abs and a Dev part, a chart of
  average ISF and profile IC and an MCI chart; the MCI equation is shown in full with its colours.
- IOB dialog: one zero line through all bars with "0" under it; basal IOB below 0 is striped in the chart.
  The IOB chip uses the IOB colour of the dialog.
- Target dialog: profile and algorithm target are one line with vertical steps, also during a temp target.
- Autosens dialog: shorter deviation heading on one line; legends line up (a tappable item sat lower). New
  "Data used" bars: hours of deviations per period, the zeros autosens adds when there is too little data,
  and a dashed line where full autosens starts (4 h), with the "too little data" note under it.
- COB dialog: absorbed meals of the last 6 h (toggle), hours by clock hour, clickable legend and equation.
- Target dialog: a state box when a temp target runs; the temp target is drawn in its own colour in the 24 h chart.
- Algorithm: determine_basal stores the SMB setting flags, max delta, the SMB hold-back values, whether the
  running temp was kept and the raw prediction curves (RtDetails). Display only: no calculation changed.
- SMB and temp basal dialogs: a loop timer at the top (last run, next run, late in red). Guard line labels on
  the line with popups for low and min BG, a strong red lane when eventual BG is below min BG, the guard mix
  bar always shown, and a "too small / no insulin" state box. The SMB bars now use one scale, so their sizes
  match the numbers.
- Temp basal dialog: "With SMB" is a BG line like the guard (naive, IOB ↓, average, target, red lane when
  below target). The hold back is shown as two bars, asked and pump (0–60 min), with a red line for a zero
  temp. A route that was not used is faded.
- Autosens: the 4 h line and the share of the ratio used.
- Algorithm: determine_basal stores dev, BGI and the delta dev was made from (RtDetails), so the guard popup
  always shows the dev sum. Display only: no calculation changed.
- Chip dialogs update while open, each time a new loop result comes in (the loop timer no longer goes stale).
- Chip dialogs: "lowest after start" has its own sign, a clock and a down arrow (⏱↓), in the chart key, sums and bars.
  The dev popup shows the three steps of the algorithm with a decision line after the one used. The delta time
  line has one row of labels and lines up through the lanes. The delta bars always show a part below and above 0.
  The delta factor popup has the same bars as the min delta popup.
- SMB dialog: the guard line marks the lows as the prediction chart does, eventual BG is a white dot with a small
  centre in the colour of the line that set it, and two lanes in their own rows: low limit to guard, and min BG
  to eventual BG. The max SMB popup shows IOB against the insulin for COB (UAM or SMB minutes), COB ÷ IC, then
  the round. Only the limit labels open popups.
- Temp basal dialog: "Without SMB" uses the same asked and pump rate charts as the hold back, high, with % of
  basal as height and 60 min on the x axis. "Current temp kept" shows the running rate and its minutes left.
- Target chart: temp targets are coloured parts of the one line again (vertical steps, no gaps), with one dot in
  the temp target colour while a temp target runs. IOB chart: no label at the dot.
- Autosens: sensitivity is shown as a ratio (1.00) everywhere, headings stay on one line, and a divider before
  "Data used". COB: part hours as "13:25 (35m)", and the hour labels have one fixed width, so all bars line up.
- Algorithm: determine_basal stores the last, short and long average delta (RtDetails). Display only.
- Delta factor and dev popups: `min( Δ last , Δ short avg ) = Δ min` with the lower delta in colour and the time
  range of each delta on a tap; the delta factor popup shows Δ expected, Δ min and Δ min ÷ Δ expected.
- Temp basal dialog: profile and algorithm basal first as the reference, then needed, then each route with its
  sums first and its rate charts after (taller, with a % axis), then all 4 basal bars with their minutes
  ("0.00 · 30m"). Hold back labels are short ("Asked: −0.56 U · 42 min"), with the long text on a tap.
- SMB dialog: guard lanes a bit lower; max IOB shows a needed below 0 as striped IOB that is too much.
- COB Abs & dev: axis units and tick labels that never repeat. Target chart: steps stay vertical after a gap.
- Algorithm: determine_basal stores the insulin activity and which rule kept the running temp, with the rate
  asked and the temp it saw (RtDetails, KeepRule). Display only: no calculation changed.
- Autosens: the 8 h and 24 h deviation charts no longer go empty. A calculation for another store (history
  browser, a newer run) cleared the arrays of a result that was already shown; now each store drops the arrays
  only of its own older results. Autosens is a percent again in the titles and headers.
- Temp basal dialog: rates are "rate · min" everywhere (state box title, asked, results). A kept temp shows a
  chain: asked → running at the time of the run, and the rule that kept it. The in range, delta and max IOB
  checks are shown as sums. The zero temp guard shows also when the temp was kept. Rate charts: axis 0/100 %/max
  with labels that never overlap, a solid max line and a light basal fill with a step line on top.
- SMB dialog: BGI opens its sum (− activity × ISF × 5). Max delta and min delta show which delta was taken.
  The max SMB popup: COB ÷ IC, then the IOB check, SMB | UAM minutes, the exact sum and a bar of the rounding to
  0.1 U. The funnel max label moves one row down when it hits the "0".
- COB dialog: the wizard's normal and eCarbs entries are one meal. In max(dev, MCI) only the used value is in
  colour, the other is crossed out. Target chart: the temp target colour covers the whole temp target.
- Chip dialogs: a value crossed out in a min() or max() keeps its own colour; only the line shows it is not used.
- Delta popups: a time line shows when each delta is measured; the deltas get their own scale and their time
  range in the label ("Δ last (2.5–7.5 min)"); unused labels are grey and crossed out, the bars stay purple. Max
  delta: BG drawn like the guard line with its 20 % lane and "lim", and the Full range toggle only for BG and
  Δ max. Min delta: BG → naive → naive + dev on one line, and Δ expected in two rows. The sum is only the check
  ("0.4 < 2.8 limit"). Main screen: "lim: 2.00". A min delta that this run did not use is faded.
- Temp basal dialog: the route is a decision tree with all questions and their values, the path taken in the
  basal colour. The decision line comes right after the route taken; the rest, also the 4-bar summary, is faded.
  Pred ↓ popup: each max() and min() as bars, with where the average and eventual BG come from.
- Algorithm basal popup: "TDD ratio". COB: the Deviation heading is white again.
- Prediction chart: the keys above and under it are in shaded boxes that touch the chart.
- Guard and BG change titles get a green check or a red cross (guard: BG and the guard at or above low; BG
  change: max delta in the SMB dialog, min delta in the temp basal dialog). The last sum of a delta popup too.
- Delta popups: the time line spans the full width, each delta in its own purple tint with its time range in
  the lane; the bars use the same tints and short labels. "lim: x" under the Δ max bar opens 20 % × BG. The dev
  popup (from the guard) shows min( Δ last , Δ short avg ) the same way. BGI: activity in the activity yellow.
- Eventual BG as bars: naive + dev (naive white, dev purple), COB end and UAM end, a line at the max.
- Pred ↓ popup: ZT·UAM ↓ opens how it is made (the case the run took); the blend bar is white; the raise of the
  average to ZT ↓ is two bars. Max SMB popup: IOB and the insulin for COB as two bars.
- Temp basal dialog: no max delta row; above min delta "SMB on" or "SMB off: reason". Fix: min delta and the
  route now use the final SMB state (smbEnabled is stored before the guard and max delta switch SMB off).
- SMB and temp basal dialogs: the decision line and the state box are one element, the box in the middle of the
  line. SMB: the line goes right after the part that blocked or decided (guard, BG change, max IOB, SMB sum,
  interval); SMB setting off puts it above the loop timer.
- Temp basal dialog: the decision line (red for a zero temp, blue for any other rate) goes after the part that
  decided, the parts after it are faded. Then a calculation for that situation (14 situations), with a title that
  says why: the checks, the insulin needed, `basal + 2 × needed`, `max( 0 , min( rate , max basal ) )`, the pump
  rate, and the minutes `60 × U ÷ basal` with each rounding as its own step and a picture of the rounding to 30
  min. ISF and max BG open where they come from. Then the asked/pump bars and profile, algorithm and temp bars.
  The BG in each `target − BG` sum opens where it comes from: the guard (low glucose suspend), eventual BG (low
  temp) and the lowest BG (high temp: the min( Pred ↓ , eventual ) bars first, then how each is made).
- Algorithm: determine_basal stores two flags for the dialog: low glucose suspend skipped (IOB very low, BG
  rising) and the temp cancelled at 55 min past the hour. Display only: no calculation changed.
## UI

- Overview: show the profile glucose target and the current sensitivity-adjusted target, with the active target highlighted. Use a direction arrow for the adjusted target.
- Overview: show the effective algorithm ISF and Wizard ISF in the sensitivity section. Mark Wizard ISF with the bolus wizard icon.
- Overview: show SMB on/off status and the configured SMB maximum basal minutes beside the loop indicator.## UI

- Overview graphs: add a selectable Time in Range bar with Very Low, Low, In Range, High, and Very High ranges.
- TIR graphs: support the current day from midnight or a rolling 24-hour view.
- TIR graphs: keep TIR exclusive from other graph series and make it available in the history browser.
- TIR graphs: move the Today and 24h choice into the graph edit screen.
## UI

- Bolus wizard: add the live BG, IOB, and COB overview bar used by the carb-entry screen.
- Bolus wizard: restore colors for the BG, temp target, trend, IOB, and COB buttons.
- Bolus wizard: order the extra settings as Use percentage, Carb time, BG, Correction, and Profile.## UI

- Overview graphs: allow more than two data fields on one graph.
- Overview graphs: the TIR merge brought the 2-field limit back when picking fields; removed again (TIR still stays alone on its graph).
- Overview graphs: use the first field on the left axis and later fields on the right axis. Fields with the same
  unit as the first (IOB with absolute IOB, BGI with deviations) share the left axis, as on master.
- Overview graphs: zoom the graphs below the glucose graph with a two-finger pinch, the same as on the glucose graph itself.
- Overview graphs: show `%sens` and VSENS with different colors. `%sens` uses the new autosens colour (rose)
  and VSENS the ISF chip colour, the same as the overview chips.
- Overview graphs: remove the 100 dp minimum and 250 dp maximum height limits.
- Overview graphs: add wizard ISF, algorithm autosens and algorithm target as dashed data fields.
- Treatment belt: each kind of event has its own colour and icon again (undoes the one grey of upstream
  d3e649db1a), also for bars and the number on joined icons. New groups: question, health, feeling, sleep,
  alcohol, site and device, settings export. The shared element colours of announcement, exercise, note,
  question and site and device changed, so their buttons and dialogs use them too. An exercise without a
  duration now shows as an icon. The unused `careportal` colour is removed.
- Automation careportal action: a "Show in treatment bar" switch (on by default). Off: the note is not drawn
  on the treatment belt, but it is still saved and still sent to Nightscout. Kept on this phone only, in the
  new local `therapy_event_looks` setting (by event time, cleaned after 90 days); no database change.
- Overview screen: hide the top controls until the content is scrolled back to the top; keep bottom controls visible.
- Overview screen: hide the top controls after 3 seconds of inactivity and keep them hidden when returning from another screen.
- Overview screen: show the top search controls when pulling down while already at the top.
- Overview screen: show and hide the top search controls with a slower, smoother slide-and-fade animation.
- Overview screen: move the content with the search bar's slide instead of snapping it into place when the animation starts.
- Overview screen: center the disabled SMB cross on the SMB icon.
- Quick Launch: remove the count badges from the Treatments and Scenes bottom-bar buttons.
- Quick Launch: make the settings action optional and configurable instead of always adding it.
feature/profile-percent-permanent

Added
- "Start profile N%" automation action: a "Permanent (no end time)" switch in the editor makes it a permanent
  switch of the current profile at N% (e.g. 100% permanent = back to 100% with no end time). Shown as
  "Start profile N%". The profile is whichever one is currently active, so no profile name is needed.
  The duration field is hidden while Permanent is on.

Changed
- Duration range in the action editor is now 1-1440 min, step 1 (was 5-1440, step 10). Validation needs
  Permanent or a duration of at least 1 min.
- A missing or broken duration in the rule JSON makes the action invalid. It no longer becomes permanent.
- Preconditions:
  - temporary switch: the profile must be at 100% (as before);
  - permanent switch: the running percentage must be different from N%. So 90% -> 100% runs, but
    100% -> 100% does not, and a trigger that stays true does not add the same switch every loop run.
- User entry / automation log note for this action uses the action description, so a permanent switch is
  not logged as "for 0 min". Temporary switches are logged as before.

Notes
- Same pump, hard-limit and insulin checks as before. Only the switch duration differs.
- A permanent switch keeps the timeshift of the running profile (for example after travel).
  A temporary switch uses timeshift 0 like upstream: when it ends, the old profile with its timeshift comes back.

Tests
- Permanent switch (valid, description, createProfileSwitch with duration 0), precondition for temporary and
  permanent switches, minimum duration of 1 min, missing duration is invalid, JSON with the permanent flag, timeshift
  kept for permanent and 0 for temporary switches.

feature/smb-max-minute-automation-toggle

Added
- Automation action "Change SMB max minutes": sets "Max minutes of basal to limit SMB" (15-120 min).
- Automation action "Change UAM SMB max minutes": sets "UAM max minutes of basal to limit SMB" (15-120 min).
  Both are ported unchanged from upstream nightscout/AndroidAPS PR #5076 (author: olorinmaia).
  Combine with a recurring time trigger and the SMB action to lower or stop SMB during chosen hours.
- "Toggle" option for the "Enable/disable SMB" automation action. It inverts the current SMB setting
  (on -> off, off -> on) instead of setting a fixed value.
  New On / Off / Toggle selector in the action editor, new string "Toggle SMB".
  Toggle is meant for manual (user action) buttons, not for automatic triggers.
- All three SMB actions (On/Off/Toggle, SMB max minutes, UAM SMB max minutes) refuse to run in simple mode.
  In simple mode these settings are fixed to their default, so a written value would only take effect later,
  when simple mode is turned off. The action now fails and posts an automation notification with the reason.

Changed
- Enable/disable SMB action JSON now stores a "toggle" field. Existing automations without it keep
  their behavior (toggle = false). Rules saved by old test builds, which stored "On", "Off" or "Toggle"
  as text, are read correctly ("Off" no longer becomes ON).
- On / Off / Toggle labels in the editor come from strings.xml (were hardcoded). Action name is now
  "Enable/Disable/Toggle SMB" (was "Flip").

Notes
- Toggle is not idempotent. Use it with one-shot triggers (time of day), not level conditions that can re-fire.
- Max-minutes values are clamped to the same limits as the manual preference.
- No change to the SMB algorithm or safety constraints.

Tests
- Added: ActionSMBMaxMinutesChangeTest, ActionUAMSMBMaxMinutesChangeTest (from PR #5076).
- Extended: ActionSMBChangeTest (toggle on/off, description, JSON, old text JSON, simple mode refusal).
- ActionSMBMaxMinutesChangeTest: simple mode refusal. Max minutes tests use the real string resolver.
- DropdownElementsTest registers the automation strings, as the app does at startup.

## 2026-11-16 — Scene automation (branch: feature/scene-automation)
Base: upstream master f77abd9 (v4.0.0 merge). Not an upstream PR.

Changes
- Run Scene action: per-action guard with three modes: do not run if any scene is
  running (default, unchanged behaviour), replace another scene but skip if the chosen
  scene is already running, always run and replace any running scene.
- Scene trigger: optional scene picker ("Any scene" by default). Now selectable in the
  trigger list (category Other); before it was only a hidden precondition.
- New Stop scene action with an option to run the follow-up (chain) scene or not.
- Stop scene can be limited to one chosen scene, or "Any scene". It only runs while that scene runs, so a
  rule for one scene does not end a scene the user started by hand. Old rules have no scene and stop any scene.
- Run Scene guard "Replace another scene, resume it when this scene ends" (2026-11-30): the replaced
  scene is started again with all its actions (TT, profile %, SMB) for the time it had left, when the new
  scene ends on its timer. A chain on the new scene wins. A manual end does not resume. One level only.
  If the replaced scene's end has already passed, its own chain starts instead.
- SceneAutomationApi: new activeSceneId(), runSceneThenResumePrevious().
- Tests: ActionRunSceneTest, TriggerSceneActiveTest, SceneAutomationApiImplTest updated;
  ActionStopSceneTest added.

Safety notes
- Default guard unchanged. A missing or unknown guard value falls back to the default.
- Replace modes can end a scene that includes a loop-mode change (its revert runs).
- "Always run" restarts the scene every 5 minutes while the rule's conditions hold.
- Stop scene restores SMB to the value it had when the scene started.
- Resume goes through SceneExecutor.activate (same checks). It never runs past the original end (rounded
  down), and it is skipped when less than 1 minute is left or the loop/pump/profile is not ready. The resumed
  scene uses its saved settings as they are now, and writes its careportal event again.
- A late scheduled end for a scene that already ended no longer ends the scene started after it.
- A scene-based trigger on a deleted scene never matches; "not exists" is then always true.
- On a build without this change: guard modes fall back to the default, scene triggers
  widen to "any scene", Stop scene actions are dropped from their rules.

Upstream compatibility
- Conflict-prone files: ActionFactory, ChooseActionSheet, ActionEditors, TriggerEditors,
  AutomationRuntime, SceneAutomationApi.

Verification: unit tests [result], emulator [result].
Revert: git revert -m 1 <merge commit>. Check rules that use scene triggers afterwards.- Quick Launch: draw the divider before Scenes across the full menu width.
- Overview screen: the screens read the scroll position only to know if they are at the top, so they are no longer
  redrawn on every scroll frame. Removed an always-visible AnimatedVisibility around the bottom bar.
- Overview graphs: three new data fields with the values the wizard and the algorithm used, drawn dashed:
  - Wizard ISF: the ISF for carbs the bolus wizard uses (the bold wizard ISF), dashed in the ISF colour beside VSENS.
  - Autosens used by the algorithm: the ratio of each loop run, dashed in the autosens colour beside SENS%.
  - Target used by the algorithm: the target of each loop run, dashed in the "adjusted" target colour.
  Wizard ISF comes from the COB buckets. Autosens and target come from a light query that reads only these two
  fields of the stored loop results with json_extract, like the VSENS query (#5248). Same-unit pairs share an axis.
- Tests: ApsResultAlgorithmValuesTest (real SQLite).
- Overview: show SMB on/off status and the configured SMB maximum basal minutes beside the loop indicator. The minutes use the same colour as the SMB icon, blue when SMB is on and red when it is off.
- Overview: split the sensitivity chip into a purple autosens chip (autosens value, and the value the algorithm used when it differs, both without a percent sign) and the blueish ISF chip.
- Overview: reserve an empty grey block beside the temp basal chip, the same size as it. A value for it comes in a later change.
- Widgets (ui-feature/new-widgets): two 4 × 2 status widgets, "AAPS status, detailed" and "AAPS status, simple". They show profile | scene, glucose with arrow, delta and age, IOB • COB, the SMB state, the 3 h graph with bolus, carb and SMB marks and the (temp) target, and the autosens, ISF and target values of the detailed or simple notification. The detailed widget shows the values without AS, ISF and 🎯 marks, like the detailed notification, to save room. Drawn by the same renderer as the notification, always in the dark colours, with the background opacity setting the other widgets use.

Ongoing status notification: selectable mode, detailed layout, no pop-up on updates

Added
- New setting Appearance > "Ongoing status notification" with three modes:
  - Live chip (default): glucose chip stays in the status bar. The drawer and
    lock screen show a coloured text card (no graph).
  - Status bar icon: no chip. The glucose value is drawn as the status bar
    icon (based on upstream PR #5553) and the notification uses the detailed
    layout with graph.
  - Live chip on lock screen only: chip and text card while locked, status bar
    icon and detailed layout when unlocked (based on upstream PR #5482).
- Detailed notification content:
  - Glucose, trend arrow, delta, time since last reading (self-updating) and
    SMB state with max minutes.
  - Glucose graph (3 h) with dashed high/low lines, target line, and a
    highlighted target line while a temp target is active.
  - IOB, COB, profile with percentage when modified, Autosens %, ISF from-to
    (purple for variable ISF, target ISF in bold) and the wizard ISF in bold.
  - Glucose, trend and delta are struck through when the reading is older than
    5 minutes, including when no new reading arrives.
- SensitivityOverviewData.isVariableIsf flag (variable ISF vs autosens ISF).
- BgGraphBitmapRenderer: optional limit lines, target line and temp target
  highlight (widget output unchanged).

Changed
- Ongoing notification channel is now "AndroidAPS-Ongoing-Status" with low
  importance (no banner or sound on each update). The old channel is removed
  once no notification uses it. Channel settings in Android start from default.
- In the non-chip states the Samsung Now Bar extras are not applied.
- An unknown stored mode (for example from an imported or older setting) gives the standard notification
  and a log warning. Before, it crashed the app from the screen on/off receiver.
- The time since the reading uses digits of equal width, so the "|" after it no longer moves every second.
- When the detailed status cannot be built or drawn, the error is logged and the standard notification is
  posted instead. The redraw when a reading turns stale can no longer crash the app.

Tests
- PersistentNotificationPluginTest: mapping of every stored mode (also the old "chip_locked" and unknown
  values), the look for each mode and lock state, and that every choice in the setting has a mode.

Known limitations
- The live chip cannot be combined with custom layouts or the graph (Android
  restriction for promoted notifications).
- On Android 17 with MetricStyle the text card is not shown.
- Collapsed height of the custom layout is limited by Android and may need
  tuning on device.
- Not built or tested yet.

Includes code adapted from nightscout/AndroidAPS PR #5482 (AkiLetschne) and
PR #5553 (Der-Schubi).

- Overview: autosens has its own colour (rose), used by the autosens chip and the autosens ratio line in the graphs.
  Before it was the scene purple, the same as a custom temp target.
- Overview: the algorithm autosens value is empty until the loop has run, instead of a made-up 100.
- Tests: SensitivityOverviewImplTest and MainViewModelTest mock what this branch added (loop sensitivities for the
  wizard ISF, the SMB max minutes flow). Known failing: SensitivityChipBlockFitTest, the wizard ISF is cut at font
  1.3 on a 210 dp wide screen. To be fixed with the chip layout change.
- Overview: SMB has its own chip beside the loop chip. It is blue when an SMB can be given now and red and crossed
  out when not. Both levels count: the constraints (SMB preference, open loop, objectives) and the algorithm's
  decision in the last loop run (for example "SMB disabled due to high temptarget"). A tap shows what limits SMB
  and the max minutes. Display only, the loop is not changed. On a client only the synced SMB preference is known.
- Tests: SmbStatusTest.

- TIR graphs: the legend shows only the name and the percentage of each range, no glucose numbers, so it is less cluttered.
- TIR graphs: the edit button sits at the top, level with the "Time in range" title, so it no longer overlaps the legend. The
  TIR graph shows no extra name row: the title already names it.
- TIR graphs: show the tight range (3.9–7.8 mmol/L, 70–140 mg/dL) as a darker green part of the In Range bar, with its own legend item.
- TIR graphs: autosens has its own colour (rose) in the theme; the autosens ratio line in the graphs uses it.
- TIR graphs: the Tight legend item is hidden when the low mark is above 7.8 mmol/L (140 mg/dL), so it never
  shows a reversed range. Spacing uses the theme values.
- Tests: TirCalculationTest (midnight and 24 h window, never past now, past days, invalid readings, tight part).
- Overview layout: the loop and SMB chips sit above the BG circle (phone circle 95 -> 103 dp, so the two chips just
  fit). Beside the circle: profile (whole width), temp basal + reserved block + temp target, IOB + COB,
  autosens + ISF. IOB and autosens are equally wide, so COB and ISF line up. The eventual BG chip is removed.
  The loop chip no longer shows the time since the last loop run: it did not fit.
- SMB chip dialog: the "SMB disabled due to high temptarget" line from the algorithm now shows the value rounded to
  whole mg/dL and also in the user's glucose unit (UI only, the algorithm is not changed). Tests: SmbStatusTest,
  MainViewModelTest.
- SMB chip dialog: has the "Enable SMB" switch. It writes the same preference as the switch in the OpenAPS SMB and
  AutoISF settings, after the same settings password. Only shown where that switch is shown and has an effect:
  a build with a loop (not a client or pump control), not in simple mode, and only with OpenAPS SMB or AutoISF.
  Constraints still apply as before. Tests: MainViewModelTest, SmbInfoDialogTest.
- BG circle: 4 dp lower and 6 dp more to the left, so the trend arrows do not touch the loop/SMB chips and the IOB chip.

## UI

- Scenes: reorder scenes with a drag handle, like the automation list. The order is saved when the drag ends and is used everywhere scenes are listed.

feature/scene-smb-minutes

Added
- Scene, SMB step: a "Change SMB minutes" switch, shown when SMB is enabled in the scene. It sets "Max minutes of
  basal to limit SMB" and the UAM one (15-120 min) while the scene runs. Off by default; old scenes do not change.
- The old minutes come back when the scene ends, on its timer or by hand, also after an app restart or when the
  scene was edited while running. A value that was changed during the scene stays.
- Simple mode: the minutes are not changed and the scene reports that this action failed.
- The start confirmation shows the minutes, and the End Scene dialog says they are restored.
