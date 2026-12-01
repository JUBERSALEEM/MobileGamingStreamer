# Workflow cleanup inventory

Archived from .github/workflows as .disabled source files (not executable workflows):

| Workflow | Previous role | Reason |
| --- | --- | --- |
| android-emulator.yml | Separate manual emulator smoke run | Owner requested APK workflow only; APK build retains its own internal install/launch/pixel checks |
| android-ui-screenshots.yml | Separate manual screenshot job | Optional old visual-QA path, not authoritative APK validation; scripts retained for future local use |
| dev-ci.yml | Separate manual development checks | Duplicate auxiliary validation path; authoritative APK workflow retains unit tests and lint |

Inventory before archival: all three manual-only, none running. Latest inspected runs were completed (success/cancelled). Workflow histories, test/build artifacts, releases, signing material and scripts are not deleted.

Kept active: android-build.yml (signed APK, unit tests, lint and internal emulator verification) and android-prerelease-publish.yml (publishes the exact verified artifact without rebuilding).

Archived files preserve the previous definitions for inspection, not immediate execution. GitHub workflow registration uses the default branch; branch-local archival does not rewrite Primary. Standalone registered workflows are disabled separately, without deleting their historical runs.
