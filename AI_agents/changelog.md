## UI

- Overview graphs: allow more than two data fields on one graph below BG. The first field uses the left axis,
  later fields the right axis. Fields with the same unit as the first (IOB with absolute IOB, BGI with
  deviations, autosens with algorithm autosens, variable ISF with wizard ISF) share the left axis.
- Overview graphs: show `%sens` and VSENS with different colors. `%sens` uses the new autosens colour (rose)
  and VSENS the ISF chip colour, the same as the overview chips.
- Overview graphs: remove the 100 dp minimum and 250 dp maximum height limits.
- Overview graphs: zoom the graphs below the glucose graph with a two-finger pinch, the same as on the glucose graph itself.
- Overview graphs: add wizard ISF, algorithm autosens and algorithm target as dashed data fields.
- Treatment belt: each kind of event has its own colour and icon again (undoes the one grey of upstream
  d3e649db1a), also for bars and the number on joined icons. New groups: question, health, feeling, sleep,
  alcohol, site and device, settings export. The shared element colours of announcement, exercise, note,
  question and site and device changed, so their buttons and dialogs use them too. An exercise without a
  duration now shows as an icon. The unused `careportal` colour is removed.
- Automation careportal action: a "Show in treatment bar" switch (on by default). Off: the note is not drawn
  on the treatment belt, but it is still saved and still sent to Nightscout. Kept on this phone only, in the
  new local `therapy_event_looks` setting (by event time, cleaned after 90 days); no database change.
