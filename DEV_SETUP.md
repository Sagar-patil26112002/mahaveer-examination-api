# Shared development environment

Use a fresh MySQL database for shared development. Configure the deployed API and any locally run API with the same DB_URL, DB_USER, and DB_PASS. Keep the database connection details on the server side. The frontend connects over HTTP to the API.

- DB_URL is the JDBC URL for the fresh shared schema.
- DB_USER and DB_PASS identify the development database account.
- JWT_SECRET is the signing secret for the API.
- CORS_ORIGINS lists the dev portal origin and local frontend origins that the API should accept.
- APP_ADMIN_EMAIL and APP_ADMIN_PASSWORD are optional. Set both on an API instance when ready to create the first Platform Admin. Startup preserves an existing account with that email.
- VITE_API_BASE_URL goes in the frontend build environment or the local frontend .env.local file. Use the deployed dev API URL for the shared portal. A locally run frontend can use the deployed API directly or a locally run API wired to the shared database.

Start the API against a fresh MySQL schema to apply V1__init_schema.sql. Use V2 and later migrations for changes after the first release. Existing development schemas with the earlier Flyway history require a separate migration plan or a fresh schema.

## Create first-release content

Start in **Platform Admin → Settings → Subjects**. Create at least one subject, then select it when creating an exam track or authoring a question. Use **Practice only** for questions whose answers students can see during practice. Exam builders accept published exam questions. In **Dual Revenue Ledger**, publish a test series for the exam track to populate the student store.

Flyway applies V2 to add subject archiving and ID-based exam-track links. Existing question subjects and exam tracks are retained. In **Institute Admin → Settings → Staff & Access**, assign a registered teacher to a batch before the teacher manages its tests.

## Razorpay end-to-end verification

Use Razorpay Test mode in the dev portal first. Enter credentials through the Platform Admin gateway settings. Configure Razorpay to send payment.captured events to the deployed API at /api/v1/billing/webhooks/razorpay. The configured webhook secret must match on both sides.

Run a student purchase and an institute invoice checkout. Confirm each order remains pending until capture, then verify the student entitlement or invoice status after refreshing. Replay the signed webhook from the Razorpay dashboard and confirm settlement happens once. Repeat with separate Live credentials and an authorized transaction when verifying the production environment.

## Exam drafts and schedules

Flyway applies V3, V4, and V5 when the API starts. Deploy the API and frontend together because exam requests now include the editing-session header. Scheduled tests have an optional opening and closing time, score release time, and solution release time. The API closes each attempt at its stored deadline and grades the last saved answers.

Use the **Exam Rules** section to enable question shuffling, answer choice shuffling, or browser activity logging. Mark questions that must keep their answer order in the Question Bank. Questions with explicit exam mappings can only be used in those tracks. Unmapped exam questions can be shared across tracks. Staff review and export attempts through **Exams ? Attempt Review**. Browser activity is advisory and does not change scores.
