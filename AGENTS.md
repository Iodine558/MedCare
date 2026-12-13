# Agent Instructions & Project Guidelines

This file contains instructions, coding conventions, and architectural guidelines for AI agents working on the MedCare Android application.

## Overview
MedCare is an Android application built with **Jetpack Compose** and **Material 3**.

## Project Structure
- `com.example.medcare`
  - `ui.patient`: Patient features & screens (`PatientHomeScreen`, `BookingScreen`, `LabResultsScreen`, `PatientProfileScreen`)
  - `ui.doctor`: Doctor features & screens (`DoctorExamScreen`, `DoctorPatientRecordsScreen`, `DoctorPrescriptionScreen`, `DoctorReportsScreen`)
  - `ui.admin`: Admin features & screens (`AdminAccountsScreen`, `AdminAuditLogScreen`, `AdminSecurityScreen`)
  - `ui.login`: Authentication & Login screens (`LoginScreen`)

## UI & Coding Guidelines
- **UI Framework:** Jetpack Compose with Material 3 (`androidx.compose.material3.*`).
- **Theming:** Prefer `MaterialTheme.colorScheme` tokens over hardcoded hex values.
- **Accessibility:** Always provide explicit, localized `contentDescription` for interactive icons and controls.
- **Interactivity:** Use `Surface` or `IconButton` for clickable icon containers to ensure proper touch target bounds and ripple effects.

## Git & GitHub Workflow
- Before making changes, inspect the repository, current branch, and worktree status. Preserve existing work and never edit directly on the default or a protected branch.
- Before starting work, verify that the current branch is the intended branch; if it is not, ask the user for confirmation before proceeding. After completing the requested change, commit and push it.
- Use a task-specific branch with a lowercase type and clear descriptive scope, such as `feature/login`, `fix/booking-crash`, or `docs/git-branching-workflow`. Do not put ticket or issue IDs in branch names (for example, avoid `feature/kan-12-login`); keep IDs in the related issue or pull request instead.
- Stage only files relevant to the task, inspect the staged diff, run relevant checks, and create a descriptive commit for the change. Never include unrelated existing changes or amend/rewrite commits unless explicitly requested.
- For GitHub actions, verify the repository and target branch before publishing. Push branches or open/update pull requests only when requested or clearly required by the task.
- If a safe task branch or isolated commit cannot be created, stop and explain the blocker rather than committing unrelated work.
- Branch names must never contain Jira IDs. Use feature/description, fix/description, or docs/description; Do not use Jira IDs in anything related to commit

---
*Add custom agent instructions and constructions below:*

