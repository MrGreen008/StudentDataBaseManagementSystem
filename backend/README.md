# Vishvaya portal backend

## Student workspace

V11 adds recurring teaching slots, live subject attendance, archives, festival dates, and exam assessments.

V12 adds a single portal owner, staff access requests and daily staff check-ins. Upgrades select the earliest enabled administrator as the initial owner. A fresh install makes the bootstrap account the owner. Other administrators can still manage the college and student accounts. Only the owner can provision or manage staff accounts and decide requests.

- Applicants request faculty or administrator access from the corresponding sign-in page. The confirmation email acknowledges the request. The owner reviews it under **Access requests**. Approval sends a temporary password. A decline requires a message and emails it to the applicant.
- **Accounts** includes a role, department and semester directory and a separate course enrollment view. **Timetable** combines weekly patterns and dated class sessions.
- **Staff availability** shows confirmed punches and staff history. Staff can request missing punches from the portal. An administrator reviews those requests before attendance changes. In **Faculty availability**, students see their assigned instructors and adviser from 10 am IST.
- **Academic bulletins** and management tables let you browse all applicable records, ten at a time. The administrator can also adjust rows per page in **Timetable** and use its **Exams** tab to view exam periods.

V13 adds faculty profiles, invigilation assignments, and staff punch approvals. Faculty use **My profile** for their photo, biography and work, and **My Teaching** for assigned subjects by semester and class. Administrators assign invigilators from **Exam schedules → Manage → Invigilators**, and faculty see their published assignments in **Exam duties**.

V16 adds **Teaching requests** for current and future course offerings. Activated faculty choose a department and subject offering, then track the decision in the same view. Administrators can approve or decline under **Teaching requests**. Approval adds the existing type of teaching assignment and creates a missing faculty profile in the offering’s department. Existing faculty profiles keep their home department.

- **Faculty → Teaching requests → Request a teaching assignment**. Select a department and the subject offering, then click **Request assignment**. If there are no choices, an administrator must check for an active course, cohort, and offering in an active term that has not ended. Existing assignments and pending requests are excluded.
- **Administration → Teaching requests → Manage teaching assignments → Assign faculty**. Select an active faculty profile, filter by course department, and select the subject, cohort, and term. To move a faculty member's home department, use **Manage faculty departments** and edit their profile. Course assignments are separate records. Retire an old assignment with its **Active** checkbox and create a new assignment when appropriate.

For direct assignment, open **College setup → Faculty profiles** and link the approved faculty account to a department. Then open **College setup → Teaching assignments → Assign faculty** and choose that profile and a course offering. An offering ties a subject to a cohort and term.

To publish recurring semester classes, set the semester number on the term and open **Timetable → Weekly patterns → Add recurring slot**. Select the teaching assignment, weekday, times and room, then choose **Save and publish**. Repeat for the weekly pattern. Spring Boot generates upcoming classes for the assigned faculty and enrolled students. **Timetable → Dated classes** handles one-off classes. To publish a timetable document, use the Timetable topic under **Portal notices**.

V14 gives **Student Attendance** a full-width class register with pages of ten students. Choose Present or Absent, or slide left for Present and right for Absent. A saved mark appears in the student's open Attendance view on the next five-second refresh. In V15, the assigned instructor first uses **Confirm class took place** after the scheduled start. For eligible classes confirmed before they end, the server saves Absent for unmarked students and finalizes the register shortly after class. Unconfirmed classes remain unmarked. A confirmation after the class ends opens manual marking and finalization. Faculty can add an optional note when changing a live mark. For a finalized class, choose the new mark, enter a reason in the row, and select Save. Both are recorded in attendance correction history. Archived semesters remain read-only. Existing finalized registers and marks are preserved.

- Set a semester number in **College setup**, then create the faculty assignment and add a slot under **Timetable → Weekly patterns**. Slots generate upcoming Monday–Friday class sessions for the chosen offering. Generation skips the festival dates in PostgreSQL and checks room, instructor and cohort conflicts.
- Faculty open an assigned class register from **Student Attendance** or **Timetable** and mark each student Present or Absent. The student’s **Attendance** page displays present marks out of conducted classes and all scheduled classes for the selected subject. The attendance target uses the conducted-class denominator. Finalize the register to accept discrepancy reports. Administrators review reports under **Student Attendance** and inspect registers in **Timetable → Dated classes**.
- Open **College setup → Terms → Archive completed terms** after a term ends. Finalize partial registers and resolve open discrepancies before archiving. The archive preserves the marks and remains visible to students in the semester picker.
- Choose Midterm 1, Midterm 2, Re-midterm, End-sem examination or End-sem practicals when creating an exam. Publish a student’s missed midterm as Absent. A re-midterm links to that original published exam and limits its register to students marked absent for that subject.

The initial festival data covers the festivals declared as statewide public holidays in Maharashtra for 2026. Vacation days and general closure notices do not receive festival coloring. [Maharashtra public holiday gazette](https://maharashtra.gov.in/site/Upload/pdf/Public-Holiday-2026.pdf)

The weekly timetable organizes teaching by department, semester and cohort. The fictional demo uses three lecture slots and one practical block per weekday. [COEP semester timetable reference](https://www.coeptech.ac.in/academics/schools/school-of-engineering-and-technology/manufacturing-engineering-and-industrial-management/time-table/)

For the existing five-student local demo only, `backend/demo/teaching-demo.sql` adds sample timetables and assessment history. Run the file in one PostgreSQL transaction after V11. It requires the five existing demo profiles and refuses to proceed if they are missing.

Run `backend/demo/assessment-sequence.sql` in a separate transaction to align the synthetic term's Midterm 1, Midterm 2, makeup, and final exam windows. Published coursework remains linked to its scores. The sequence uses the [COEP academic calendar](https://www.coeptech.ac.in/wp-content/uploads/2026/10/Academic-Calendar-2026-27_-final.pdf) as a reference for grouping exams into term windows.

### Staff attendance device bridge

Set a unique `PORTAL_DEVICE_TOKEN` of at least 32 characters in the deployment environment. A trusted vendor adapter should send one event per verified punch to `POST /api/integrations/staff-punches` over HTTPS with `Authorization: Bearer <token>`. Map device staff identifiers to portal staff account UUIDs before sending. Send the check-in before the matching check-out. Reuse the same event UUID when retrying a punch.

The JSON fields are `eventId`, `staffId`, `punch` (`CHECK_IN` or `CHECK_OUT`), `occurredAt` (an ISO 8601 timestamp with an offset), and `availableUntil` (an IST time after check-in, omitted for check-out). An accepted event updates the directory at the next 15-second refresh while the page is open. The adapter determines the time from a device punch to its arrival at the portal. The endpoint accepts punch metadata only. Fingerprints and face images stay with the device system.

### Local demo logins

The teaching demo creates sign-ins for the third-year and fourth-year students and two CSE faculty. The CSE semester-eight roster has ten students, including Kabir. Start the local app once to apply Flyway migrations, then run these commands with JDK 21 and Maven from the repository root.

```powershell
mvn -f backend/pom.xml -DskipTests package
Push-Location backend/target
jar xf vishvaya-portal-0.1.0-SNAPSHOT.jar BOOT-INF/lib
Pop-Location
java -cp "backend/target/BOOT-INF/lib/*" backend/demo/ProvisionTeachingDemo.java
```

Open `backend/target/portal-demo-logins.md` for the four local sign-ins and student enrollment numbers. The file is ignored by Git. The setup uses the loopback PostgreSQL connection from the root `.env` and populates the fictional 2026 teaching scenario if the fixture accounts are absent. Each of the five demo students has an eight-semester plan. Completed terms have archived attendance, and later terms have scheduled classes and sample exams. Rerunning refreshes synthetic attendance through the current day and keeps existing attendance corrections, reports, and published results. The two test instructors can check in manually. Other fictional instructors have sample check-in windows during the remaining teaching days.

### Enter student and faculty data in the portal

- In **College setup** create the department, program, cohort, term, subject and course offering. In **Accounts → Create account** create a student sign-in. Under **Students → Unassigned students**, assign the department and cohort. Use the student directory to move or deactivate a student. Deactivation revokes sign-in and preserves campus records.
- In **Faculty directory**, link an approved faculty account to its home department. Assign teaching under **Teaching requests → Manage teaching assignments** or review an instructor's request for a course offering.
- Administrators use **Students → Course enrollments** to attach subjects. Faculty use **Course enrollments** for their active assignments and can enroll students from the offering's cohort. Edit enrollment dates to end an enrollment with recorded data. Removal is available for unarchived enrollments without attendance or exam results.
- In **Timetable → Dated classes**, create a class within its term. Once it starts, an administrator or the assigned instructor can open the register, confirm the class took place, and enter Present or Absent. Finalized marks require a correction reason and archived registers stay read-only. Enter marks and results in **Exam schedules** to publish grades.
- Administrators can record a missing staff check-in or check-out with a reason in **Staff availability**. The existing seven-day window and separate reviewer for an administrator's own attendance still apply.

Flyway V10 adds optional semester numbers, course formats, enrollment numbers, dates of birth, class advisers and dated portal notices. Maintain the official profile fields and course formats in **College setup**. A class adviser must be an enabled faculty account. The adviser’s email appears to their assigned student when the faculty account has an email address. Existing records can leave the new fields empty.

Students edit **About me** and their own profile photo in **My profile**. JPEG and PNG uploads are limited to 2 MB and converted to JPEG before storage. The photo and profile endpoints require a student session and resolve the account from that session.

Choose an **Event date** for holidays, exam forms, practical deadlines, or academic events when publishing a portal notice. A dated holiday appears in the affected student’s calendar while the notice is published. The same audience and approval rules apply. Classes, attendance, and exams use the student’s academic records and campus time.

## Release 4 exams and student services

Restart Spring Boot to apply Flyway V9. In **Exam schedules**, administrators create a regular or backlog exam for a course offering and configure the maximum and passing scores. Use Draft while setting up the exam, then Scheduled to publish its schedule. Regular exam rosters come from enrollment on the exam date. Faculty can view schedules for their assigned offerings.

After entering every eligible student's score, use **Publish results** once the exam ends. Students see only their own published scores, passing thresholds, and outcomes. An eligible student with an outstanding failed result can request an upcoming backlog exam for the same offering. Approved registrations form the backlog roster.

Use **Student requests** to review backlog registrations, result corrections, revaluations, certificate requests, and scholarship or account-support questions. A result correction requires a new score. Revaluation can confirm the existing score or record a change. The request preserves the decision and the previous score. Use the office response for the next step, including certificate pickup instructions. Update the office descriptions, instructions, or verified contact email in **Office guidance**. Students see the same information in **Help & offices**.

Exam and service requests use the existing role-scoped API prefixes. The student endpoints are `/api/student/exams`, `/api/student/results`, `/api/student/backlog-exams`, and `/api/student/services/**`. Administrators manage exams at `/api/admin/exams/**` and the request queue and office guidance at `/api/admin/student-services/**`. The faculty schedule is at `/api/faculty/exams`. Edits use CSRF and record revisions.

## Release 3 academic operations

Restart Spring Boot to apply Flyway V8. To try the academic workflows, create a program, cohort, term, course and offering in **College setup**. Link synthetic student and faculty accounts to profiles and assign the faculty member to the offering. In **Enrollments**, assign students from that cohort to the offering and set the effective date range. In **Timetable**, schedule a class using the teaching assignment, campus time (IST), and a room. The timetable flags unavailable faculty so an administrator can edit or cancel the affected class.

- Faculty open an assigned class in **Timetable**, select a mark for everyone on the roster, and submit after the start time. Students can then see their own marks in **Attendance**.
- Students file discrepancies from their attendance history. The instructor or an administrator can accept with a corrected mark or reject with a reason. A submitted register retains its original marks and remains attached to the scheduled class.
- **Faculty availability** supports planned leave and a day-of status in campus time. A day-of update takes precedence over planned leave. Timetables display the status and update time. Staff notes stay within the administrator and owning faculty member's views.
- In **Portal notices**, choose Timetable, Exam dates, or Holiday to publish to **Academic bulletins** using the existing audience, approval, and document permissions.

The new APIs live under `/api/admin/academic`, `/api/faculty/academic`, and `/api/student/academic`. Timetable reads take `week=YYYY-MM-DD` as the first campus date of a seven-day window. Schedule writes accept timestamps with offsets. Writes use the portal CSRF token and carry the last-read revision on edits. A 409 means a scheduling/business conflict or an outdated record. Reload after an outdated-record response.

## Demo registration and Gmail email

Students can register directly from their portal sign-in page. Registration asks for a preferred username, full name, ten-digit mobile number, email and a session-bound CAPTCHA. Username and email are unique, and the normalized full-name/mobile pair must also be unique. Students receive generated temporary passwords on registration. Faculty and administrators receive temporary passwords once their access requests are approved. All accounts must change their temporary password before accessing their dashboard.

Configure these settings in the ignored root `.env` for Gmail SMTP, then restart Spring Boot.

```dotenv
PORTAL_SMTP_HOST=smtp.gmail.com
PORTAL_SMTP_PORT=587
PORTAL_SMTP_USERNAME=your-sender@gmail.com
PORTAL_SMTP_PASSWORD=your-google-app-password
PORTAL_MAIL_FROM=your-sender@gmail.com
PORTAL_SMTP_TLS=true
```

Create an app password on the sending Google account with 2-Step Verification enabled. Workspace policies can affect app-password availability. Keep it in the local environment file. [Google app-password guidance](https://support.google.com/mail/answer/185833)

Registration fails with a clear email-service error if mail is unavailable, and account creation rolls back when delivery fails. Login accepts username or email and enforces the selected portal on the backend. Use Change password in the account menu to set a recovery email for existing accounts, with current-password confirmation. Forgot password sends a six-digit, ten-minute, single-use code, with a one-minute resend cooldown and five verification attempts. A successful reset invalidates existing sessions. Unknown accounts receive the same request response. Passwords and reset codes are stored as one-way hashes and omitted from logs.

CAPTCHA refresh has a separate allowance of thirty requests per IP per minute. Sign-in, registration and password-recovery routes each have their own ten-request allowance. Rate-limit responses include the remaining wait in `Retry-After`. The refresh control shows a countdown and prevents overlapping requests. CAPTCHA refresh failures leave the original form error visible.

For SMTP failures, the UI distinguishes mailbox authentication, network connection and TLS failures. Logs contain a safe error category without provider responses, addresses or credentials. If Gmail rejects authentication, check the sending address and the Google-generated app password for that same account. After correcting the settings, restart the application and retry registration. Registration sends temporary credentials, while Forgot password sends a code only when an eligible account and recovery email exist.

## Portal notices and documents

Overview refreshes when opened. Administrators see all portal notices, including drafts and pending requests. Faculty see published notices addressed to them or all faculty, plus student-wide notices and notices for their actively assigned cohorts. Individually addressed student notices are available to the recipient and administrators. Students see only published student notices matching any cohort or individual restriction.

Faculty may save notices for assigned cohorts and submit them for administrator approval. Administrators approve or reject each submission in Portal notices. Any faculty content change requires a new approval. Public website announcements are administered by administrators. Permission to read a notice also controls document downloads.

An optional PDF of up to 5 MB can be attached to a portal notice. Files are stored in PostgreSQL and downloaded as attachments through an authenticated endpoint. Uploads check the PDF signature, size and filename.

Both themes are available through the sun/moon control and the selection persists in the browser. Form errors appear beside the form, clear when edited, and the page-level message expires after eight seconds. Tables refresh on revisiting management sections.

## Release 2 identity

Release 2 adds session-based sign-in at `/portal.html`, administrator account and college setup forms, faculty assignment and student profile dashboards, and public announcement publishing for authorized staff.

Administrators maintain departments, programs, cohorts, terms, courses, honors/minors, offerings, student and faculty profiles, and assignments. Searchable tables show existing records. Linked-record dropdowns select departments, programs, cohorts, courses, terms, offerings, faculty and matching-role accounts. Save an existing code to update it. Retire records with the active flag and hide departments with the visible flag. The backend preserves referenced records and attributes writes to the authenticated account.

The login page accepts a `role` query parameter of `STUDENT`, `FACULTY` or `ADMIN` to choose the photograph and sign-in presentation. The chosen portal must match the authenticated account role. Photography reuses the generated demo assets under `frontend/dist/images`. Account settings hold password changes, while Overview shows role-specific notices and academic information. Student service panels identify the planned releases for results and academic operations.

Portal notices are separate from public announcements. `GET /api/portal/notices` returns published, currently valid notices matching the signed-in role and any cohort or individual restrictions. Authorized publishers use `GET /api/staff/portal-notices` and `PUT /api/staff/portal-notices/{id}`. The write body contains title, summary, audience, optional cohortCode and accountId, published, publishedAt and optional expiresAt. Administrators can target any role, cohort or matching-role account. Faculty can submit their own student notices for assigned cohorts for administrator approval. The backend verifies assignment scope on each write. Templates create unpublished draft examples that require verified details before publication. Date pickers use the browser's local timezone and submit timestamps with an offset.

`GET /api/admin/setup` returns resource field definitions. `GET /api/admin/setup/{resource}` lists records, and `PUT` to the same path saves a complete record. Student and faculty dashboards use `/api/student/dashboard` and `/api/faculty/dashboard` and derive scope from the session. `GET /api/staff/announcements` lists announcements, and `PUT /api/staff/announcements/{uuid}` publishes or updates a notice using category, title, summary, priority, published, publishedAt and optional expiresAt. Timestamps include a timezone. Announcement and department reads query PostgreSQL directly so scheduling and visibility changes take effect on subsequent requests. College overview metrics retain Redis caching.

For the first administrator, set `PORTAL_BOOTSTRAP_LOGIN` and `PORTAL_BOOTSTRAP_PASSWORD` in the ignored root `.env`, then start the application. Use a password with at least 12 characters and at most 72 UTF-8 bytes. Sign in and change the temporary password. Remove the bootstrap settings after provisioning. A restart with bootstrap settings preserves existing accounts and credentials. The Docker preview also reads the bootstrap settings from the root `.env`.

Sessions expire after 30 idle minutes. Password changes require a fresh sign-in. Resets, permission changes and deactivation invalidate existing sessions on their next request. QA and production use Secure session cookies and require HTTPS. Sign-in accepts ten attempts per client IP per minute per application instance. The limiter uses the direct connection address, so proxy deployments must configure a trusted client-address strategy before sharing this limit across users behind a proxy.

| Endpoint | Behavior |
| --- | --- |
| `GET /api/auth/csrf` | Returns a session CSRF token and its header name |
| `POST /api/auth/login` | Accepts URL-encoded `username` and `password`, returns 204 or generic 401 |
| `GET /api/auth/me` | Returns the signed-in account without credentials |
| `POST /api/auth/password` | Accepts `currentPassword` and `newPassword`, invalidates the session |
| `POST /api/auth/logout` | Invalidates the session |
| `GET /api/admin/accounts` | Lists accounts for administrators |
| `POST /api/admin/accounts` | Creates an account from `login`, `displayName`, `role` and `temporaryPassword` |
| `PUT /api/admin/accounts/{id}/permissions` | Sets `role`, `enabled` and `canPublish`, preserves an active administrator |
| `POST /api/admin/accounts/{id}/reset-password` | Accepts `temporaryPassword`, revokes sessions and requires a password change |

Fetch a fresh CSRF token after sign-in and send it with every authenticated mutation, login and logout. Account roles are `ADMIN`, `FACULTY` and `STUDENT`. Temporary-password accounts can inspect their own identity, change their password and log out. Swagger UI and OpenAPI now require an administrator session.

Run `mvn test` with JDK 21. The HTTP/PostgreSQL integration test runs when `R2_TEST_DATABASE_URL` and `R2_TEST_DATABASE_PASSWORD` point to a fresh, disposable PostgreSQL database owned by `postgres`. It migrates through V3 and V7, seeds a portal notice, applies V11, then starts the application to apply V12 through V18. It checks identity, staff approval, admission enquiry review and replies, teaching requests, notice behavior, concurrent and recurring timetable writes, exam publication and student calendar scope. Use a new disposable database on each run.

The Spring Boot application serves the public website and its API from the same origin. PostgreSQL stores the public profile, announcements, and admission enquiries. Redis caches college overview metrics for two minutes. Flyway creates and seeds the database schema on first startup.

## Open in IntelliJ IDEA

1. Open the repository in IntelliJ IDEA and choose **Load Maven Changes** when prompted for `backend/pom.xml`.
2. Set the project SDK to JDK 21. This computer has a JDK at `C:\Program Files\Java\jdk-21`.
3. Keep the run configuration working directory at the repository root so Spring Boot can load the ignored root `.env` file.
4. Start the existing PostgreSQL and Redis containers with `docker compose up -d` from the repository root.
5. Run `edu.vishvaya.portal.VishvayaPortalApplication` from the editor.

The root `.env` file must contain the same database and Redis passwords used by Compose. Do not commit `.env`.

The shared IntelliJ run configuration is a standard Java Application configuration, so it does not require the Spring Boot IDE plugin. It sets `SPRING_PROFILES_ACTIVE=dev`. The `qa` and `prod` profiles require their own database and Redis environment variables; do not use those profiles locally without the matching environment secrets.

## Backend structure and coding conventions

- `api` contains HTTP controllers, request/response DTOs, and API error mapping. Keep database access out of controllers.
- `service` contains service contracts; `service.impl` contains application logic and transaction boundaries.
- `persistence` contains PostgreSQL queries and row mapping. Release 1 uses `JdbcTemplate`, so it does not need JPA entity classes; add domain entities only when a persistence model benefits from them.
- Keep each Java source file below 500 lines. Split cohesive responsibilities into focused types before a file approaches that limit.
- Validate input at the API boundary, keep error responses safe for clients, and log failures server-side. Never log enquiry names, phone numbers, email addresses, passwords, tokens, or other personal data.
- Use constructor injection, descriptive names, small methods, and explicit transactions for write workflows.

The student dashboard resolves the profile from the authenticated account ID.

## Publishing and deployment

GitHub stores the source; it does not run this Spring Boot application. For a portfolio demo, a public repository is appropriate once its contents have been checked for secrets and personal data. A live demo needs a hosting service for the Spring Boot app and persistent PostgreSQL storage. Redis can be added as a hosted cache; the demo can also run without relying on cached data if the application is configured for that. Docker Compose is useful for local development and simple demos, but production data should use persistent storage and backups.

Do not publish the local `.env` file or use real student records on a public demo. Keep credentials in the host's secret/environment configuration. Choose a host and domain only when you are ready to make the demo public; GitHub Pages alone cannot run this backend or database.

## Local endpoints

- Website: `http://localhost:8080/`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Health: `http://localhost:8080/actuator/health`
- Announcements: `GET /api/public/announcements`
- College metrics: `GET /api/public/overview`
- Departments: `GET /api/public/departments`
- Admission form: `POST /api/public/enquiries`

The public homepage reads announcements, metrics, and department names from the API. Submitting the admission form validates consent, stores the enquiry in PostgreSQL, and returns a reference to the applicant. In the administration or faculty portal, open **Admission Enquiries** to browse existing and new submissions, filter by status, and open an enquiry to review contact details and the message. The list starts with the newest submissions. Choose **Mark in review** or **Mark resolved** to update the shared record. **Refresh enquiries** loads the latest submissions and status changes.

V17 adds revision checks to existing and new enquiries. The staff-only API uses `GET /api/staff/admission-enquiries` and `PUT /api/staff/admission-enquiries/{reference}` with `status` (`IN_REVIEW` or `RESOLVED`) and the last-read `revision`. Writes require CSRF protection and record the authenticated reviewer in the existing audit columns.

V18 adds **Email reply** in the enquiry detail view. Staff type a message and can attach one PDF up to 5 MB. The application sends through the configured portal SMTP account to the address submitted with the enquiry. Enquiries without an email address show the phone follow-up instructions. Reply history is shared by both staff roles and keeps the reply text, sender, time, delivery state, and attachment name. Staff can resolve the enquiry after sending.

The reply history and multipart send endpoint use `/api/staff/admission-enquiries/{reference}/replies`. Send with an `id` UUID, `message`, and optional `file`. The server records the attempt before contacting SMTP, then marks it sent when SMTP accepts the message. A repeated ID cannot send a second email. If delivery is unconfirmed, check with the mail provider before sending again.

Database rows carry `created_by`, `created_at`, `updated_by`, and `updated_at` audit metadata. Existing seed data is attributed to `SYSTEM`; public admission enquiries are attributed to `PUBLIC`. Authenticated writes take the actor ID from the Spring Security principal. PostgreSQL updates `updated_at` automatically; the application sets `updated_by` on authenticated updates.

After connecting IntelliJ's Database tool to the local PostgreSQL container, enquiries can be reviewed with:

```sql
SELECT id, full_name, phone_number, email, programme_of_interest, status,
       created_by,
       TO_CHAR(created_at AT TIME ZONE 'Asia/Kolkata', 'DD Mon YYYY, HH12:MI:SS AM') || ' IST' AS created_at_display,
       updated_by,
       TO_CHAR(updated_at AT TIME ZONE 'Asia/Kolkata', 'DD Mon YYYY, HH12:MI:SS AM') || ' IST' AS updated_at_display
FROM admission_enquiry
ORDER BY created_at DESC;
```

## Optional all-in-Docker preview

From the repository root, run `docker compose --profile demo up --build -d`. This builds and starts the web application alongside PostgreSQL and Redis. The default Compose profile remains database-only for IntelliJ development.
