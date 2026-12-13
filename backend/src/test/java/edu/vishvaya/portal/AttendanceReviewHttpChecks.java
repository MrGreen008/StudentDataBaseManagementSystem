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
    }
}
