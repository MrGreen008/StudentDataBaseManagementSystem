# Release 7 security audit

Reviewed on 5 December 2026 against the local `dev` checkout. The scope covers the public college website and the student, faculty, and administration portals. Tests use synthetic data in disposable databases.

## Findings and fixes

| Finding | Fix | Regression evidence |
| --- | --- | --- |
| Faculty notice queries ignored individual student and cohort restrictions. Attachment downloads inherited that visibility. | Notice lists and downloads share the same visibility rules. A student-specific notice is visible to its recipient and administrators. Student cohort notices are visible to faculty with an active assignment to that cohort. Faculty access to their own draft attachments and permission to upload an attachment both require a current cohort assignment. | An authenticated faculty session is denied a student-specific PDF, can read an assigned cohort PDF, and loses access after the assignment is removed. An administrator and the intended student retain their applicable access. |
| Temporary-password sessions could access profile and recovery-contact APIs before activation. The password-change check used the request URI without accounting for a servlet context path. | The filter uses the path within the application and limits those sessions to public APIs and the endpoints used for account identity, CSRF, password change, and sign-out. | A temporary-password session can inspect its sign-in identity and change its password. Profile and contact routes return Forbidden while activation is pending. |
| Unexpected exceptions could put raw database or request details in server logs. | The fallback handler logs the exception type and first stack location. Clients still receive a generic error. | Source review of the fallback handler. |
| Docker excluded the root environment file but could send environment variants or nested copies in its build context. | Docker now excludes those files throughout the build context. Compose continues to load runtime values from the local environment. | Build-context check with harmless example files. |

## Controls reviewed

- Spring Security checks roles at API entry points and the services and repositories enforce ownership or assignment. Role or credential changes invalidate stale sessions through the account security version.
- Browser sessions use CSRF protection. The public admission enquiry and token-authenticated staff device integration are the two deliberate POST exceptions. The device integration also requires a configured token.
- Registration challenges are session-bound and single-use. Password reset codes expire, have an attempt limit, and are bound to the account security version. Password changes revoke stale sessions.
- QA and production configure Secure cookies. Local Compose publishes the app, database, and cache on loopback. The local environment file and generated demo credentials are ignored by Git.
- Attachment downloads set an attachment disposition and prevent content sniffing. Uploads check the filename, size, and basic PDF signature.

## Verification results

| Check | Result |
| --- | --- |
| Maven and HTTP integration suite | 6 passed, zero skipped. Flyway applied migrations through V15 on disposable PostgreSQL. Coverage included activation, stale-session revocation, notice scope, attachment access, and public enquiries. |
| Frontend tests and Chrome | 7 frontend tests passed. Separate Chrome sessions exercised the public site and all three portals, including attendance marking, corrections, and the student view. |
| Secrets and Docker context | No matches for four configured secret values across 149 source and documentation files. No root `.env` commits appeared in the Git refs available locally. Docker excluded root and nested environment files in a scratch build using placeholders. |
| Dependency advisories | OSV returned no matches for the 104 packaged Maven artifact versions checked on the audit date. Container base layers and frontend CDN assets were outside this dependency check. |

The application passed the checks above in the local demo environment. Deployment security and integration behavior still require QA in the intended environment.

## Teaching requests follow-up

- Faculty requests and history are scoped to the signed-in faculty account. Only administrators can list the review queue and decide requests. Request writes keep browser-session CSRF protection and recheck the actor's account and security version inside the transaction.
- Approval creates the teaching assignment and records the decision in one transaction. A pending request grants no class access. Existing owner-only staff account approval continues through **Access requests**.
- The disposable PostgreSQL HTTP suite covers V16, the faculty/admin role boundary, missing CSRF tokens, duplicate submissions, decline and resubmission, approval, and recurring class generation using the approved assignment.

## Admission enquiry review

- The shared inbox gives active administration and faculty accounts access to enquiry contact details and status updates. The public route still accepts submissions. Staff inbox responses use `Cache-Control: no-store`.
- Status changes require CSRF protection and an up-to-date revision. The service rechecks the signed-in account and records the reviewer through the existing audit columns.
- The disposable PostgreSQL HTTP suite applied V17 over an existing enquiry and verified public submission, both staff roles, denied anonymous and student access, a missing CSRF token, and a stale update.
- V18 uses the applicant address stored on the enquiry as the sole email recipient. Staff reply routes retain CSRF and role checks. Attachments use the existing PDF size and file signature checks. A durable send attempt ID prevents replaying the same submission, and reply history distinguishes SMTP acceptance from unconfirmed delivery.

## Portal workflow audit

- The admin student and faculty directories reuse the administrator-only account and college setup APIs. Faculty enrollment reads and writes require an active assignment to the offering. The student must also be in the offering's cohort. Enrollment removal and date changes preserve recorded attendance, and enrollment removal preserves exam results.
- Administrators can use the register controls for any class. Faculty register actions still require assignment to the dated class. Confirmation, correction reasons and archive rules apply to both roles. Direct staff punches require an administrator, a reason, and a different target account.

- Administrators can open attendance discrepancies and view live, finalized, and archived class registers. Faculty reach the same confirmation and marking controls from Timetable and Student Attendance. Existing instructor assignment checks determine who can read or mark faculty registers.
- An administrator or assigned faculty reviewer can close an obsolete discrepancy with a rejection reason after the mark has been corrected elsewhere. Accepting a correction still requires the original mark revision. Archived terms reject new discrepancies and dated-class edits.
- Notice edits and PDF attachments now save together. A failed attachment validation cannot publish a new notice or change an existing one. Faculty submissions still require cohort assignment and administrator approval.

## Deployment checks

- Verify HTTPS, cookie behavior, proxy headers, rate limiting, mail delivery, and staff device integration in the intended QA environment. Authentication throttling is per process and uses the direct peer address.
- Review PDF malware scanning, spam protection on public enquiries, monitoring, and backup recovery before accepting live college data.
- Include the twelve generated department image files and the CAPTCHA regression test when preparing the release commit. These were untracked when the audit began. Keep the ignored local credentials out of the commit.
