feature/scene-smb-minutes

Added
- Scene, SMB step: a "Change SMB minutes" switch, shown when SMB is enabled in the scene. It sets "Max minutes of
  basal to limit SMB" and the UAM one (15-120 min) while the scene runs. Off by default; old scenes do not change.
- The old minutes come back when the scene ends, on its timer or by hand, also after an app restart or when the
  scene was edited while running. A value that was changed during the scene stays.
- Simple mode: the minutes are not changed and the scene reports that this action failed.
- The start confirmation shows the minutes, and the End Scene dialog says they are restored.
