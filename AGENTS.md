# Repository working rules

- Preserve existing work and work only on the Arena session's active branch. Never destructively clean/reset or switch branches.
- User authorization (2026-11-25): commit and push all preserved uncommitted work, then commit and push completed changes promptly to the current branch. Do not leave completed source changes only locally. This supersedes the earlier no-commit/no-push restriction; never push to a different branch.
- Run relevant checks before commits; accurately document unverified Android/native/physical behavior. A preservation commit is not a production-readiness claim.
- Build APKs from the exact pushed candidate using the existing authorized workflow; retain version in the downloadable APK filename. Never substitute an older APK.
- Never commit secrets, generated build outputs, caches, or diagnostic captures containing private data.
- Never commit PNG images (including reference screenshots, render captures, or evidence). Keep captures in ignored local/build output or CI artifacts only. Evidence workflows must not commit/push image files to the branch.
- Never include generated or AI-produced images in app code, resources (`res/`), or the repository tree. All app artwork must be vector drawables, Compose drawing, or real user-selected media.
