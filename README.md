# Gitsync

Android git client (Kotlin, Jetpack Compose, JGit). UI ported from the GitLab-style HTML mockup.

- Clone / add local repos over HTTPS with an access token (stored encrypted)
- Folder picker with nested or direct clone, live clone progress
- README rendering (Markdown + HTML), commit author avatars
- Pull, push, force push (hold to confirm), commit all, branch switch
- Files / Commits / Changes tabs, commit diffs, working-tree diffs
- Background auto sync via WorkManager (commit -> pull -> push)

## Build
GitHub Actions builds a debug APK on every push to main (.github/workflows/build.yml).
Local: `gradle :app:assembleDebug` (needs JDK 17 + Android SDK 34).
