# Agent Instructions & Project Guidelines

These instructions describe the architecture and conventions of the MedCare Android app.

## Overview

MedCare is a native Android application built with Kotlin, Jetpack Compose, and Material 3. It provides separate patient, doctor, and administrator experiences and can use local demo data or a Render-hosted MedCare server backed by PostgreSQL on Neon.

## Repository Layout

- `app/src/main/java/com/example/medcare/`
  - `MainActivity.kt`: application composition root; creates shared data/session/network services, handles authentication, and selects the role-specific app.
  - `data/`: domain models, `MedCareDatabase` local SQLite storage and demo seeding, `MedCareApiClient` HTTP/JSON access, `MedCareRepository` shared data access, `BookingCheckInRepository` booking and queue workflows, and session/network helpers.
  - `ui/patient/`, `ui/doctor/`, `ui/admin/`: role-level Compose apps and feature screens. Each role's `*App.kt` owns that role's destination selection and screen composition.
  - `ui/login/`: login experience.
  - `ui/components/`: shared role scaffold, navigation, buttons, cards, top bar, and state views.
  - `ui/state/`: shared UI state types.
  - `ui/theme/`: app-wide Material theme, colors, shapes, and typography.
- `app/src/test/`: local unit tests.
- `app/src/androidTest/`: device/emulator tests.
- Gradle build configuration is in the root and `app/` build files.

## Architecture & Data Flow

- `MainActivity` wires the database, session manager, network monitor, API client, and repository, then shows login or the app matching the authenticated user's role.
- Compose screens receive the shared repository and invoke its operations; keep persistence and HTTP details in `data/`, not in UI screens.
- `MedCareRepository` is the shared boundary for app data. It uses the remote API when the API URL is configured and the session is not in demo mode; otherwise it uses the local SQLite database. Preserve both paths when changing data behavior.
- The remote backend runs on Render and connects to a Neon-hosted PostgreSQL database. The Android app accesses it through the API, not directly through PostgreSQL; keep database credentials on the backend.
- `BookingCheckInRepository` owns booking availability, appointment booking, QR check-in, and clinic queue operations. Keep related behavior there rather than duplicating it in screens.
- `MedCareApiClient` reads `MEDCARE_API_BASE_URL` from `local.properties` through the app's Gradle `BuildConfig`. Keep API paths and JSON contracts compatible with the backend.
- The separate backend repository is located at `C:\Users\ASUS\Documents\University\HocKy126\repo\MedCareServer`. The Android app repository is the current workspace; do not assume backend source files are inside it.
- `AuthSessionManager` owns persisted login/session state. Keep role and account-specific UI state scoped to the current account; `MainActivity` keys the authenticated UI by account ID and role to prevent stale state crossing accounts.

## UI & Coding Guidelines

- Use Jetpack Compose and Material 3 (`androidx.compose.material3.*`).
- Prefer `MaterialTheme.colorScheme` and theme typography/shapes over hardcoded colors or styling.
- Keep patient, doctor, and admin experiences in their respective packages; put genuinely shared UI in `ui/components/`.
- Use the existing loading, empty, error, and offline UI-state patterns where applicable.
- Provide explicit, localized `contentDescription` values for interactive icons and controls.
- Use `Surface` or `IconButton` for clickable icon containers to preserve touch targets and ripple feedback.
- Preserve demo-mode behavior, offline/retry feedback, and responsive layouts when changing screens or data access.
- Do not put real patient information, credentials, or access tokens in source code, fixtures, logs, or screenshots. Keep local configuration private.

## Git & GitHub Workflow

- Before making changes, inspect the repository, current branch, and worktree status. Preserve existing work and never edit directly on the default or a protected branch.
- Before starting work, verify that the current branch is the intended branch; if it is not, ask the user for confirmation before proceeding.
- Commit or push only when the user explicitly authorizes the action. Always ask for permission before committing or pushing if it has not already been granted.
- Use a task-specific branch with a lowercase type and clear descriptive scope, such as `feature/login`, `fix/booking-crash`, or `docs/git-branching-workflow`. Do not put ticket or issue IDs in branch names; keep IDs in the related issue or pull request instead.
- Stage only files relevant to the task, inspect the staged diff, run relevant checks, and create a descriptive commit for the change. Never include unrelated existing changes or amend/rewrite commits unless explicitly requested.
- For GitHub actions, verify the repository and target branch before publishing. Open or update pull requests only when requested or clearly required by the task.
- If a safe task branch or isolated commit cannot be created, stop and explain the blocker rather than committing unrelated work.
- Branch names and commit messages must not contain Jira IDs.
