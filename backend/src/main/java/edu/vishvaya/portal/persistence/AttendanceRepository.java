package edu.vishvaya.portal.persistence;

import edu.vishvaya.portal.api.AcademicRequests.*;
import edu.vishvaya.portal.api.TeachingScheduleController.LiveMark;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AttendanceRepository {
    private static final String ELIGIBLE_STUDENTS = """
            SELECT e.student_id FROM academic_enrollment e
            JOIN student_profile p ON p.account_id=e.student_id AND p.active
            JOIN portal_account a ON a.id=e.student_id AND a.enabled AND a.role='STUDENT'
            WHERE e.offering_code=s.offering_code
              AND (s.starts_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN e.starts_on AND e.ends_on
            """;
    private final JdbcTemplate jdbc;

    public AttendanceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean confirm(UUID session, long revision, String actor) {
        return jdbc.update("""
                UPDATE academic_session SET attendance_confirmed_at=CURRENT_TIMESTAMP,
                    attendance_confirmed_by=?,updated_by=?,revision=revision+1
                WHERE id=? AND revision=? AND state='SCHEDULED' AND starts_at<=CURRENT_TIMESTAMP
                    AND attendance_confirmed_at IS NULL
                """,actor,actor,session,revision)==1;
    }

    public List<Map<String, Object>> roster(UUID session) {
        return jdbc.queryForList("""
                SELECT p.account_id AS student_id,p.name AS student,p.enrollment_number,m.mark,m.revision
                FROM academic_session s JOIN academic_enrollment e ON e.offering_code=s.offering_code
                JOIN student_profile p ON p.account_id=e.student_id
                JOIN portal_account a ON a.id=p.account_id
                LEFT JOIN attendance_records m ON m.session_id=s.id AND m.student_id=e.student_id
                WHERE s.id=? AND s.state='SCHEDULED' AND p.active AND a.enabled AND a.role='STUDENT'
                    AND (s.starts_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN e.starts_on AND e.ends_on
                UNION
                SELECT m.student_id,COALESCE(p.name,a.display_name) AS student,p.enrollment_number,m.mark,m.revision
                FROM attendance_records m JOIN portal_account a ON a.id=m.student_id
                LEFT JOIN student_profile p ON p.account_id=m.student_id WHERE m.session_id=?
                ORDER BY enrollment_number NULLS LAST,student,student_id
                """, session, session);
    }

    public void submit(UUID session, Register input, String actor) {
        jdbc.batchUpdate("""
                INSERT INTO attendance_mark (session_id,student_id,mark,submitted_mark,created_by,updated_by)
                VALUES (?,?,?,?,?,?)
                ON CONFLICT (session_id,student_id) DO UPDATE SET mark=EXCLUDED.mark,
                    submitted_mark=EXCLUDED.submitted_mark,updated_by=EXCLUDED.updated_by,
                    revision=attendance_mark.revision+CASE WHEN attendance_mark.mark<>EXCLUDED.mark THEN 1 ELSE 0 END
                """, input.marks().entrySet().stream()
                .map(entry -> new Object[]{session, entry.getKey(), entry.getValue().name(), entry.getValue().name(),
                        actor, actor}).toList());
        jdbc.update("""
                UPDATE academic_session SET state='SUBMITTED',revision=revision+1,updated_by=? WHERE id=?
                """, actor, session);
    }

    public boolean liveMark(UUID session, UUID student, LiveMark input, String actor) {
        int changed;
        if (input.revision()==null) {
            changed=jdbc.update("""
                    INSERT INTO attendance_mark (session_id,student_id,mark,submitted_mark,created_by,updated_by)
                    VALUES (?,?,?,?,?,?) ON CONFLICT DO NOTHING
                    """,session,student,input.mark().name(),input.mark().name(),actor,actor);
        } else {
            changed=jdbc.update("""
                    UPDATE attendance_mark SET mark=?,revision=revision+1,updated_by=?
                    WHERE session_id=? AND student_id=? AND revision=?
                    """,input.mark().name(),actor,session,student,input.revision());
        }
        if (changed!=1) return false;
        jdbc.update("UPDATE academic_session SET revision=revision+1,updated_by=? WHERE id=?",actor,session);
        return true;
    }

    public boolean matchesSubmission(UUID session, Map<UUID, Mark> marks) {
        var submitted = jdbc.queryForList("""
                SELECT student_id,submitted_mark FROM attendance_mark WHERE session_id=?
                """, session);
        return submitted.size() == marks.size() && submitted.stream().allMatch(row ->
                row.get("submitted_mark").equals(java.util.Objects.toString(marks.get(row.get("student_id")), null)));
    }

    public boolean correctMark(UUID session,UUID student,LiveMark input,String actor) {
        var previous=mark(session,student).orElse(null);
        if (previous==null || !input.revision().equals(previous.get("revision"))) return false;
        String old=(String)previous.get("mark"), next=input.mark().name();
        if (old.equals(next)) return true;
        if (!liveMark(session,student,input,actor)) return false;
        jdbc.update("""
                INSERT INTO attendance_correction(id,session_id,student_id,old_mark,new_mark,reason,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?)
                """,UUID.randomUUID(),session,student,old,next,input.reason().strip(),actor,actor);
        return true;
    }

    public List<UUID> dueRegisters(int size) {
        return jdbc.query("""
                SELECT s.id FROM academic_session s JOIN course_offering o ON o.code=s.offering_code
                JOIN academic_term t ON t.code=o.term_code
                JOIN portal_account a ON a.id=s.instructor_id AND a.enabled AND a.role='FACULTY'
                WHERE s.state='SCHEDULED' AND s.auto_close_attendance
                  AND s.ends_at<=CURRENT_TIMESTAMP AND s.attendance_confirmed_at<=s.ends_at
                  AND t.attendance_closed_at IS NULL AND t.active AND
                """+AcademicRepository.TEACHES+"""
                  AND (EXISTS (SELECT 1 FROM attendance_mark m WHERE m.session_id=s.id) OR EXISTS (
                """+ELIGIBLE_STUDENTS+"""
                  ))
                ORDER BY s.ends_at,s.id LIMIT ?
                """,(rs,n)->rs.getObject(1,UUID.class),size);
    }

    public void closeWithAbsences(UUID session) {
        jdbc.update("""
                INSERT INTO attendance_mark(session_id,student_id,mark,submitted_mark,created_by,updated_by)
                SELECT s.id, roster.student_id,'ABSENT','ABSENT','SYSTEM','SYSTEM'
                FROM academic_session s CROSS JOIN LATERAL (
                """+ELIGIBLE_STUDENTS+"""
                ) roster WHERE s.id=? ON CONFLICT (session_id,student_id) DO NOTHING
                """,session);
        jdbc.update("""
                UPDATE attendance_mark SET submitted_mark=mark WHERE session_id=? AND submitted_mark<>mark
                """,session);
        jdbc.update("""
                UPDATE academic_session SET state='SUBMITTED',revision=revision+1,updated_by='SYSTEM' WHERE id=?
                """,session);
    }

    public List<Map<String, Object>> history(UUID student) {
        return jdbc.queryForList("""
                SELECT s.id AS session_id,s.starts_at,o.name AS course,o.code AS offering_code,m.mark,m.revision
                FROM attendance_records m JOIN academic_session s ON s.id=m.session_id
                JOIN course_offering o ON o.code=s.offering_code
                WHERE m.student_id=? ORDER BY s.starts_at DESC,s.id
                """, student);
    }

    public Optional<Map<String, Object>> mark(UUID session, UUID student) {
        return jdbc.queryForList("""
                SELECT mark,revision FROM attendance_records WHERE session_id=? AND student_id=?
                """, session, student).stream().findFirst();
    }

    public Optional<Map<String, Object>> report(UUID id) {
        return jdbc.queryForList("""
                SELECT * FROM attendance_report WHERE id=? FOR UPDATE
                """, id).stream().findFirst();
    }

    public boolean openReport(UUID id, UUID session, UUID student, Report input, String original) {
        return jdbc.update("""
                INSERT INTO attendance_report (id,session_id,student_id,explanation,original_mark,mark_revision,
                    created_by,updated_by) VALUES (?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
                """, id, session, student, input.explanation(), original, input.markRevision(),
                student.toString(), student.toString()) == 1;
    }

    public void decide(UUID id, UUID session, UUID student, Decision input, String mark, UUID actor) {
        if (input.accepted()) {
            jdbc.update("""
                    UPDATE attendance_mark SET mark=?,revision=revision+1,updated_by=?
                    WHERE session_id=? AND student_id=?
                    """, mark, actor.toString(), session, student);
        }
        jdbc.update("""
                UPDATE attendance_report SET decision=?,corrected_mark=?,review_reason=?,reviewed_by=?,
                    reviewed_at=CURRENT_TIMESTAMP,updated_by=?,revision=revision+1 WHERE id=?
                """, input.accepted() ? "ACCEPTED" : "REJECTED", mark, input.reason(),
                actor, actor.toString(), id);
    }

    private static final String REPORTS = """
                SELECT r.id,r.session_id,r.student_id,a.display_name AS student,s.starts_at,o.name AS course,
                    r.explanation,r.original_mark,r.decision,r.corrected_mark,r.review_reason,
                    r.reviewed_at,r.revision,r.created_at
                FROM attendance_report r JOIN academic_session s ON s.id=r.session_id
                JOIN course_offering o ON o.code=s.offering_code JOIN portal_account a ON a.id=r.student_id
                """;
    private static final String REPORT_ORDER = " ORDER BY (r.decision='OPEN') DESC,r.created_at DESC,r.id";
    private static final String FACULTY_REPORTS =
            REPORTS + " WHERE s.instructor_id=? AND " + AcademicRepository.TEACHES + REPORT_ORDER;
    private static final String STUDENT_REPORTS = REPORTS + " WHERE r.student_id=?" + REPORT_ORDER;
    private static final String ADMIN_REPORTS = REPORTS + REPORT_ORDER;

    public List<Map<String, Object>> reports(String role, UUID actor) {
        return switch (role) {
            case "FACULTY" -> jdbc.queryForList(FACULTY_REPORTS, actor);
            case "STUDENT" -> jdbc.queryForList(STUDENT_REPORTS, actor);
            default -> jdbc.queryForList(ADMIN_REPORTS);
        };
    }
}
