# Gitsync

Android git client (Kotlin, Jetpack Compose, JGit). UI ported from the GitLab-style HTML mockup.

- Clone / add local repos over HTTPS with an access token (stored encrypted)
- First-run setup: storage access and a default repository folder
- Clone popup with nested or direct clone, live progress, cancel
- File viewer and editor with syntax highlighting; image viewer
- SSH (generate or import a key; host keys trusted on first use)
- Branches, merge, rebase, stash, reset, revert, cherry-pick, tags, conflicts, patches (apply / am / export)
- Git console and a searchable file tree
- README rendering (Markdown + HTML), commit author avatars
- Fetch / Pull / Push dock (long-press Pull or Push for more), searchable branch sheet
- Pull, push, force push (hold to confirm), commit all, branch switch
- Files / Commits / Changes tabs, commit diffs, working-tree diffs
- Background auto sync via WorkManager (commit -> pull -> push)

## Build
GitHub Actions builds a debug APK on every push to main (.github/workflows/build.yml).
Local: `gradle :app:assembleDebug` (needs JDK 17 + Android SDK 34).

File icons come from [Material Icon Theme](https://github.com/material-extensions/vscode-material-icon-theme) (MIT, licence in `app/src/main/assets/licenses`).
