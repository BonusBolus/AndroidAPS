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
Revert: git revert -m 1 <merge commit>. Check rules that use scene triggers afterwards.