# MedCare

<p align="center">
  <strong>Simple, connected healthcare management for patients, doctors, and administrators.</strong>
</p>

<p align="center">
  <a href="https://developer.android.com/"><img src="https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white" alt="Android"></a>
  <a href="https://developer.android.com/jetpack/compose"><img src="https://img.shields.io/badge/Built%20with-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose"></a>
  <a href="https://opensource.org/license/mit"><img src="https://img.shields.io/badge/License-MIT-yellow.svg" alt="MIT License"></a>
</p>

<!-- Replace this placeholder with a real product screenshot or demo GIF. -->
<p align="center">
  <img src="docs/images/medcare-hero-placeholder.png" alt="MedCare app preview placeholder" width="850">
</p>

MedCare is an Android healthcare application designed to make everyday clinic workflows easier to understand and use. Patients can manage their appointments and health information, doctors can manage care workflows, and administrators can keep the service organized.

For backend setup and deployment, see [server/README.md](server/README.md).

## Features

### For patients

- View a personal healthcare dashboard.
- Book an appointment.
- View upcoming and previous appointments.
- Check laboratory and clinical results.
- Review personal information.
- Access help and healthcare assistant features.
- Use appointment check-in features.

### For doctors

- View patient records.
- Review patient identity and allergy information.
- Conduct and update examinations.
- Record diagnoses, notes, symptoms, and vital signs.
- Create prescriptions and clinical orders.
- Review reports and schedules.
- Scan appointment check-in codes.

### For administrators

- Manage user accounts.
- Activate, lock, and unlock accounts.
- Review the audit log.
- Access security controls.
- Manage administrator profile information.

### Also included

- Separate experiences for each user role.
- Demo mode with fictional sample data.
- Connection to a Render-hosted MedCare backend with a Neon-hosted PostgreSQL database.
- Light and dark themes.
- Layouts that adapt to phones and larger screens.
- Offline connection status and retry support.

## Screenshots

These are placeholders for the final screenshots. Replace the image paths when the screenshots are ready.

| Login | Patient dashboard |
| --- | --- |
| ![Login screen placeholder](docs/images/login-placeholder.png) | ![Patient dashboard placeholder](docs/images/patient-dashboard-placeholder.png) |

| Appointment booking | Doctor workspace |
| --- | --- |
| ![Appointment booking placeholder](docs/images/patient-booking-placeholder.png) | ![Doctor workspace placeholder](docs/images/doctor-workspace-placeholder.png) |

| Administrator workspace | Tablet layout |
| --- | --- |
| ![Administrator workspace placeholder](docs/images/admin-workspace-placeholder.png) | ![Responsive layout placeholder](docs/images/responsive-layout-placeholder.png) |

## Try the demo

The app includes fictional accounts so the main user experiences can be explored without a backend.

All demo accounts use:

```text
Password: medcare123
```

| Role | Demo identifier |
| --- | --- |
| Patient | `BN-DEMO-001` |
| Patient | `BN-DEMO-002` |
| Doctor | `BS-DEMO-001` |
| Administrator | `QT-DEMO-001` |

> These accounts are for local demonstrations only. Do not use real patient information in the demo database or screenshots.

## Getting started

### Requirements

- Android Studio
- JDK 11 or later
- Android SDK 37
- An Android emulator or device running Android API 24 or later

### Run the app

1. Clone the repository:

   ```bash
   git clone https://github.com/Iodine558/MedCare.git
   cd MedCare
   ```

2. Open the project in Android Studio.
3. Allow Gradle to finish syncing.
4. Select the `app` configuration.
5. Run it on an emulator or connected Android device.
6. Sign in with one of the demo accounts above.

To build the debug APK from a terminal:

```bash
./gradlew assembleDebug
```

On Windows:

```powershell
.\gradlew.bat assembleDebug
```

The generated APK is located at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Backend connection

The MedCare backend runs on Render and uses PostgreSQL hosted by Neon. The Android app communicates with the backend over its API; it does not connect directly to PostgreSQL. Local demo mode continues to use the app's SQLite database and does not require the backend.

To connect the app to a compatible backend, set its base URL in the root `local.properties` file:

```properties
MEDCARE_API_BASE_URL=https://your-medcare-api.example.com
```

For a server that sleeps when idle, such as a Render free web service, you can
increase the response timeout (in milliseconds) to allow it to wake up:

```properties
MEDCARE_API_READ_TIMEOUT_MS=90000
```

The default is 15000 ms. A longer timeout also delays network error feedback.

Gradle includes the API URL in the app's build configuration, so it must not contain credentials. Keep `local.properties` private, configure database credentials only on the backend, and never commit access tokens, private keys, or real healthcare data.

The patient AI chat requires an authenticated online account and a backend
configured with `MEDCARE_AI_API_KEY` and `MEDCARE_AI_MODEL`. Chat text is sent
to the AI provider configured by the backend; demo mode does not contact an AI
provider.

## Testing

Run the local unit tests with:

```bash
./gradlew test
```

Run the Android device tests with an emulator or connected device:

```bash
./gradlew connectedAndroidTest
```

## Project status

MedCare is an actively developed application prototype. The included data and accounts are fictional and intended for demos, coursework, and local development. Production use would require secure data handling, operational monitoring, and a review of applicable healthcare regulations.

## License

MedCare is distributed under the [MIT License](LICENSE).
