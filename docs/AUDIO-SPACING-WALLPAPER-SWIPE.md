# Audio spacing, wallpaper and swipe corrections

Source evidence from the supplied Audio capture and 0.5.61:
- The capture diagnostics group nested an inset container around raised rows,
  with no arrangement spacing. Removed that extra well, added 12dp row gaps.
- Shared rows now use 14dp horizontal / 12dp vertical padding, a 12dp label/value
  gap and bounded weighted value width. Glass rows receive their own glass skin.
  Diagnostics panels use 12dp row spacing too.
- Neu returned before any ambient wallpaper was painted; Clay's ambient variant
  ignored the chosen radius; Glass dark-mode spots were extremely faint and Ambient
  vs Aurora differed mainly by radius. Replaced with explicit distinct compositions:
  Ambient pools, stronger/smaller Aurora mesh pools, solid Matte, solid plus Grid.
  Grid remains painted once in the shared root/sampler; all materials honour choice.
- Glass dark ambient now has visible pink/cyan/violet fields without switching the
  user's dark preference. Light Glass remains colourful. No 100% reference claim.
- Audio idle mute configuration is labelled UNMUTED instead of falsely LIVE when
  capture is not running. Source/mute behavior is unchanged.
- Horizontal swipes switch main tabs Stream/Scenes/Audio/Settings. No wraparound,
  no navigation out of nested routes or scene editor. A 64dp minimum horizontal
  gesture with 1.5x axis dominance is required. Child-consumed gestures (sliders,
  horizontal selectors, vertical scrolling) and multitouch cancel tab switching.

Local Python source checks: 91 passed; duplicate imports and diff whitespace clean.
New JVM routing tests added but not executed yet. Android compilation, gesture/device
interaction, wallpaper captures and contrast validation remain unperformed in this
step. No CI, APK build, release, commit or push was performed.
