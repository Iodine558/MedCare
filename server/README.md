# ktor-sample

This project was created using the [Ktor Project Generator](https://start.ktor.io).

Here are some useful links to get you started:
 * [Ktor Documentation](https://ktor.io/docs/home.html)
 * [Ktor GitHub page](https://github.com/ktorio/ktor)
 * [Ktor Slack chat](https://app.slack.com/client/T09229ZC6/C0A974TJ9). [Request an invite](https://surveys.jetbrains.com/s3/kotlin-slack-sign-up).


## Features
Here's a list of features included in this project:

| Name | Description |
|------|-------------|
| [Authentication](https://start.ktor.io/p/io.ktor/server-auth) | Provides extension point for handling the Authorization header |
| [Authentication JWT](https://start.ktor.io/p/io.ktor/server-auth-jwt) | Handles JSON Web Token (JWT) bearer authentication scheme |
| [Status Pages](https://start.ktor.io/p/io.ktor/server-status-pages) | Provides exception handling for routes |
| [Content Negotiation](https://start.ktor.io/p/io.ktor/server-content-negotiation) | Provides automatic content conversion according to Content-Type and Accept headers |
| [kotlinx.serialization](https://start.ktor.io/p/io.ktor/server-kotlinx-serialization) | Handles JSON serialization using kotlinx.serialization library |


## Building & Running
To build or run the project, use one of the following tasks:


| Task | Description |
|------|-------------|
| `./gradlew test`    | Run the tests     |
| `./gradlew build`   | Build the project |
| `./gradlew run`     | Run the server    |

If the server starts successfully, you'll see the following output:
```
2024-12-04 14:32:45.584 [main] INFO  Application - Application started in 0.303 seconds.
2024-12-04 14:32:45.682 [main] INFO  Application - Responding at http://0.0.0.0:8080
```

## PostgreSQL demo database

The Android repository contains `database/MedCare-postgresql.sql`, which creates
the schema and fictional demo records. Run it only against a database intended
for demo data; the demo accounts have a publicly known shared password.

Configure the backend using environment variables:

- `MEDCARE_JDBC_URL`: `jdbc:postgresql://<host>:5432/<database>?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory`
- `MEDCARE_DB_USER` and `MEDCARE_DB_PASSWORD`: the database credentials.
- `MEDCARE_JWT_SECRET`: a unique, unpredictable secret; the development
  fallback must not be used on a public server.
- `MEDCARE_HOST` and `PORT`: the interface and port to bind. The Docker image
  sets `MEDCARE_HOST=0.0.0.0` and uses the hosting provider's `PORT`.
- `MEDCARE_CLINIC_TIME_ZONE`: IANA time zone for appointment slots; defaults to
  `Asia/Ho_Chi_Minh`. Configure it to match the clinic before creating slots.

Never put credentials in the repository or use real patient data for the demo.
The host's free tier may sleep and delay requests.

## Render deployment

The `MedCareServer` service deploys from `main` using `server/` as its Docker
root. Automatic deploys require the Render GitHub app to have access to this
repository and the service to use connected Git credentials. Its build filter
includes all repository paths so changes outside `server/` can trigger deploys.
If a push does not deploy, check the service's Events page and verify its Git
credentials and the Render GitHub app's repository access.

For PostgreSQL integration tests, seed a disposable PostgreSQL database with
the script and apply `database/availability-postgresql.sql`, then set `MEDCARE_TEST_POSTGRES_URL`, `MEDCARE_TEST_POSTGRES_USER`, and
`MEDCARE_TEST_POSTGRES_PASSWORD`, and run `./gradlew test`. These tests create
data in that database and are skipped when the variables are not set.

## Appointment availability

Before deploying the booking API, apply `database/availability-postgresql.sql`
to the existing PostgreSQL database, or `database/availability-sqlserver.sql`
for SQL Server. These additive migrations create no slots. A doctor must publish
real availability before patients can book; the server rejects appointments
without a matching future slot or when capacity is exhausted. Appointment times
are clinic-local times in `MEDCARE_CLINIC_TIME_ZONE`.

## Care upgrade (reviews, queue, imaging, revenue)

Before deploying this version, apply `database/care-upgrade-postgresql.sql`
to the existing PostgreSQL database, or `database/care-upgrade-sqlserver.sql`
for SQL Server. The script is additive and can be run again safely. Without it
the API fails, because it reads the new columns. Uploaded review evidence and
X-ray images are stored in `dbo.media_files`.

## Consultation-result push notifications

Before enabling FCM, apply `database/notifications-postgresql.sql` to the
existing PostgreSQL database. This additive migration does not seed data.
Grant the backend's database user access to the new tables. Configure
application-default Google credentials for a service account with permission
to send Firebase Cloud Messaging messages for the Android app's Firebase
project, and set `MEDCARE_FCM_ENABLED=true`. For a service-account JSON file,
set `GOOGLE_APPLICATION_CREDENTIALS` to its private server-side path; never
commit or include that file in the Android app. Restart the server after
configuration. If FCM is disabled, registration returns 503 and completed
consultations are saved normally without queuing notifications.

An authenticated patient registers each device. Completed consultation
creation queues a generic data-only message for each registered device in the
same database transaction. A background worker retries pending messages;
unregistered FCM tokens are removed. A patient must have registered a device
before the result is created. The push contains only an account ID and event
ID, not diagnosis or other clinical details. Delivery can be delayed by FCM,
the hosting service sleeping, or device notification settings. The Android app
filters messages by the last account that enabled notifications and clears
that account on explicit sign-out.

## AI assistant

The authenticated patient endpoint `POST /ai/chat` forwards up to 20 recent
chat turns to an OpenAI-compatible chat-completions API. Configure the backend
environment with:

- `MEDCARE_AI_API_KEY`: provider API key.
- `MEDCARE_AI_MODEL`: model name enabled for that key.
- `MEDCARE_AI_API_URL`: optional full chat-completions URL; defaults to
  `https://api.openai.com/v1/chat/completions`.

Keep the API key only in the backend's secret environment configuration. Chat
messages are sent to the configured provider and are not saved to MedCare's
database. The assistant is for general health information, not diagnosis or
treatment.
