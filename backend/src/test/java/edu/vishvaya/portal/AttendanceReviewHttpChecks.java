package edu.vishvaya.portal;

import java.net.http.HttpClient;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

final class AttendanceReviewHttpChecks {
    static void verify(AdmissionEnquiryHttpChecks.Request request, HttpClient admin, String adminCsrf,
                       HttpClient faculty, String facultyCsrf, JdbcTemplate jdbc, UUID student, UUID teacher)
            throws Exception {
        String api = "/api/admin/academic";
        UUID session = UUID.randomUUID();
        UUID report = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO academic_term (code, name, starts_on, ends_on, created_by, updated_by)
                VALUES ('audit-term', 'Synthetic audit term', DATE '2025-02-01', DATE '2025-02-28', 'SYSTEM', 'SYSTEM')
                """);
        jdbc.update("""
                INSERT INTO course_offering (code, name, course_code, cohort_code, term_code, created_by, updated_by)
                VALUES ('audit-offering', 'Synthetic audit offering', 'cs101', '2026', 'audit-term', 'SYSTEM', 'SYSTEM')
                """);
        String facultyApi = "/api/faculty/academic";
        String ownEnrollment = facultyApi + "/enrollments/o1/" + student;
        String unassignedEnrollment = facultyApi + "/enrollments/audit-offering/" + student;
        String dates = "{\"startsOn\":\"2026-01-01\",\"endsOn\":\"2026-06-01\"}";
        var choices = request.send(faculty, "GET", facultyApi + "/enrollment-choices", "", null, null);
        assertTrue(choices.body().contains("\"offering_code\":\"o1\""));
        assertFalse(choices.body().contains("audit-offering"));
        assertEquals(404, request.send(faculty, "PUT", unassignedEnrollment, dates,
                "application/json", facultyCsrf).statusCode());
        assertEquals(204, request.send(faculty, "DELETE", ownEnrollment, "{\"revision\":0}",
                "application/json", facultyCsrf).statusCode());
        assertEquals(204, request.send(faculty, "PUT", ownEnrollment, dates,
                "application/json", facultyCsrf).statusCode());
        jdbc.update("""
                INSERT INTO academic_session
                    (id, offering_code, instructor_id, cohort_code, room, starts_at, ends_at, state, created_by, updated_by)
                VALUES (?, 'audit-offering', ?, '2026', 'Audit room',
                    TIMESTAMPTZ '2025-02-03 10:00:00+05:30', TIMESTAMPTZ '2025-02-03 11:00:00+05:30',
                    'SUBMITTED', 'SYSTEM', 'SYSTEM')
                """, session, teacher);
        jdbc.update("""
                INSERT INTO attendance_mark (session_id, student_id, mark, submitted_mark, revision, created_by, updated_by)
                VALUES (?, ?, 'PRESENT', 'ABSENT', 1, 'SYSTEM', 'SYSTEM')
                """, session, student);
        jdbc.update("""
                INSERT INTO attendance_report
                    (id, session_id, student_id, explanation, original_mark, mark_revision, created_by, updated_by)
                VALUES (?, ?, ?, 'Synthetic outdated discrepancy', 'ABSENT', 0, 'SYSTEM', 'SYSTEM')
                """, report, session, student);
        String register = "/sessions/" + session + "/register";
        assertTrue(request.send(admin, "GET", api + register, "", null, null).body().contains("\"mark\":\"PRESENT\""));
        assertEquals(404, request.send(faculty, "GET", "/api/faculty/academic" + register, "", null, null).statusCode());
        String mark = "/sessions/" + session + "/marks/" + student;
        String correction = "{\"mark\":\"PRESENT\",\"revision\":1,\"reason\":\"Reviewed class record\"}";
        assertEquals(404, request.send(faculty, "PUT", facultyApi + mark, correction,
                "application/json", facultyCsrf).statusCode());
        assertEquals(204, request.send(admin, "PUT", api + mark, correction.replace("PRESENT", "ABSENT"),
                "application/json", adminCsrf).statusCode());
        assertEquals(204, request.send(admin, "PUT", api + mark, correction.replace("\"revision\":1", "\"revision\":2"),
                "application/json", adminCsrf).statusCode());
        assertTrue(request.send(admin, "GET", api + "/reports", "", null, null).body().contains(report.toString()));
        assertFalse(request.send(faculty, "GET", "/api/faculty/academic/reports", "", null, null).body().contains(report.toString()));
        String decision = "/reports/" + report + "/decision";
        String reject = "{\"accepted\":false,\"reason\":\"Already corrected in the register.\",\"revision\":0}";
        assertEquals(404, request.send(faculty, "PUT", "/api/faculty/academic" + decision,
                reject, "application/json", facultyCsrf).statusCode());
        assertEquals(409, request.send(admin, "PUT", api + decision,
                "{\"accepted\":true,\"correctedMark\":\"PRESENT\",\"reason\":\"Reviewed\",\"revision\":0}",
                "application/json", adminCsrf).statusCode());
        assertEquals(204, request.send(admin, "PUT", api + decision, reject, "application/json", adminCsrf).statusCode());
        assertEquals(204, request.send(admin, "POST", api + "/attendance-terms/audit-term/archive",
                "", null, adminCsrf).statusCode());
        var archivedRegister = request.send(admin, "GET", api + register, "", null, null);
        assertTrue(archivedRegister.body().contains("\"archived\":true"));
        assertTrue(archivedRegister.body().contains("\"mark\":\"PRESENT\""));
        var timetable = request.send(admin, "GET", api + "/timetable?week=2025-02-03", "", null, null);
        assertTrue(timetable.body().contains("\"archived\":true"));
        assertEquals(409, request.send(admin, "PUT", api + mark, correction,
                "application/json", adminCsrf).statusCode());
        verifyStaffAttendance(request, admin, adminCsrf, faculty, facultyCsrf, teacher);
    }

    private static void verifyStaffAttendance(AdmissionEnquiryHttpChecks.Request request, HttpClient admin,
                                              String adminCsrf, HttpClient faculty, String facultyCsrf, UUID teacher)
            throws Exception {
        String staffHistory = "/api/admin/availability/history/" + teacher;
        String day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(1).toString();
        String checkIn = """
                {"punch":"CHECK_IN","occurredAt":"%sT10:00:00+05:30","availableUntil":"17:00",
                 "reason":"Synthetic staff register checked"}
                """.formatted(day);
        assertEquals(403, request.send(faculty, "POST", staffHistory, checkIn,
                "application/json", facultyCsrf).statusCode());
        assertEquals(204, request.send(admin, "POST", staffHistory, checkIn,
                "application/json", adminCsrf).statusCode());
        assertTrue(request.send(faculty, "GET", "/api/faculty/availability/history", "", null, null).body().contains(day));
    }
}
