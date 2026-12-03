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
  new local `therapy_event_looks` setting (by event time, cleaned after 30 days); no database change.
- Custom look on the treatment belt. A scene (last editor step) and the automation actions "Careportal
  event" and "Notification" (new "Look" section) choose a colour ("Automatic" = the type colour, a swatch,
  or a custom colour), an opacity for the bar, and, for automation, an icon (scenes use their own icon).
  The event the scene or rule writes is drawn in that look. "Notification" also gets the "Show in
  treatment bar" switch. The look is kept in `therapy_event_looks`, not in the database.
- Nightscout: an event with a look is uploaded with an extra `aapsLook` object (colour, opacity, icon,
  scene or rule id and name), for an own analysis app. Nightscout keeps it and does not show it; events
  without a look are sent as before.
- Look picker: "Custom colour" is a colour wheel (tap or drag, the colour shows at once) with a brightness
  slider, instead of the hue, saturation and brightness sliders.
- Treatment belt: two rows. A bar (a scene) that starts within 60 min of the bar before goes one row lower,
  so the end icon of one scene and the start icon of the next no longer overlap. An icon at a moment goes to
  the other row than the bar that runs at that time: above a low bar, below a high one.
