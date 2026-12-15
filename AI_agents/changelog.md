## UI

- Overview: show the profile glucose target and the current sensitivity-adjusted target, with the active target highlighted. Use a direction arrow for the adjusted target.
- Overview: show the effective algorithm ISF and Wizard ISF in the sensitivity section. Mark Wizard ISF with the bolus wizard icon.
- Overview: show SMB on/off status and the configured SMB maximum basal minutes beside the loop indicator. The minutes use the same colour as the SMB icon, blue when SMB is on and red when it is off.
- Overview: split the sensitivity chip into a purple autosens chip (autosens value, and the value the algorithm used when it differs, both without a percent sign) and the blueish ISF chip.
- Overview: reserve an empty grey block beside the temp basal chip, the same size as it. A value for it comes in a later change.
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
- Overview chips follow the loop mode. SMB chip: blue only in closed loop; LGS, open loop, paused and disabled loop
  show it red with the reason (open loop sets only the temp basal, LGS limits IOB to 0). Algorithm values (adjusted
  target arrow, algorithm autosens, variable/effective ISF, "carbs required") are hidden when the loop result is not
  in use: loop disabled (the loop does not run, its last result stayed) or the last run older than 9 min. Paused modes
  keep them (the algorithm still runs). Also fixes the target in the notification, widget and watch. Display only.
  Tests: ProfileExtensionKtTest, SensitivityOverviewImplTest, SmbStatusTest.
