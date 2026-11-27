# UI rewrite backup

Source commit: `8256edf0d6876ff17ba146311c36111954e18e02`

`pre-rewrite-source-and-wiring.tar.gz` preserves the entire pre-deletion app/src tree (including MainActivity, services, resources, tests and functional wiring), plus app/build.gradle.kts. Restore individual files only as wiring references; replacement UI is to be written from scratch from the upcoming references.

`DELETED_UI_FILES.txt` lists UI/theme Kotlin files removed from the active source tree. MainActivity, OAuth activities, overlay service and other mixed functional files remain active to preserve their behavior and callback contracts. Their old rendering must be replaced during the rewrite, not reused as the design.

## Wiring references inside the archive
- AppShell.kt: StudioUiState, StudioActions, routes and screen callbacks.
- MainActivity.kt: state assembly, callbacks, permissions, destinations and OAuth launch.
- AetherSettingsPage.kt: destination/account callbacks and validation plumbing.
- studio/: scene editor, source, canvas and inspector callbacks.
- overlay/FloatingControlService.kt: overlay service lifecycle and broadcast handlers.
- chat/: real Google OAuth and provider/session management.

## Intentional intermediate state
The app does not compile after UI removal. No replacement design, build or release has been attempted. Backend/state/persistence sources and resources remain until their new UI consumers are implemented.
