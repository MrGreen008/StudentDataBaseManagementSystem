package edu.vishvaya.portal.persistence;

import edu.vishvaya.portal.api.TeachingScheduleController.Slot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class TeachingScheduleRepository {
    private static final String CAMPUS_TODAY = "(CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date";
    private static final String SLOT_DATES = """
            SELECT (d.day::date+w.start_time) AT TIME ZONE 'Asia/Kolkata' AS starts_at,
                (d.day::date+w.end_time) AT TIME ZONE 'Asia/Kolkata' AS ends_at
            FROM generate_series(GREATEST(t.starts_on,(CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date),
                t.ends_on, INTERVAL '1 day') d(day)
            WHERE EXTRACT(ISODOW FROM d.day)=w.weekday
                AND (d.day::date+w.start_time) AT TIME ZONE 'Asia/Kolkata' > CURRENT_TIMESTAMP
                AND NOT EXISTS (SELECT 1 FROM campus_festival_holiday h WHERE h.holiday_on=d.day::date)
            """;
    private final JdbcTemplate jdbc;

    public TeachingScheduleRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String,Object>> slots() {
        return jdbc.queryForList("""
                SELECT w.id,w.offering_code,w.instructor_id,w.weekday,w.start_time::text,w.end_time::text,w.room,
                    w.active,w.revision,o.name AS course,co.name AS cohort,t.name AS term,t.semester_number,
                    d.name AS department, a.display_name AS instructor
                FROM weekly_timetable_slot w JOIN course_offering o ON o.code=w.offering_code
                JOIN college_cohort co ON co.code=o.cohort_code JOIN college_program p ON p.code=co.program_code
                JOIN academic_department d ON d.code=p.department_code JOIN academic_term t ON t.code=o.term_code
                JOIN portal_account a ON a.id=w.instructor_id ORDER BY d.name,t.semester_number,w.weekday,w.start_time
                """);
    }

    public boolean canSchedule(Slot input) {
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM course_offering o JOIN academic_term t ON t.code=o.term_code
                JOIN faculty_assignment a ON a.offering_code=o.code JOIN faculty_profile f ON f.code=a.faculty_code
                JOIN portal_account p ON p.id=f.account_id
                WHERE o.code=? AND f.account_id=? AND o.active AND a.active AND f.active AND p.enabled
                    AND p.role='FACULTY' AND t.active AND t.semester_number IS NOT NULL
                    AND t.attendance_closed_at IS NULL AND t.ends_on-t.starts_on <= 366
                    AND t.ends_on >=
                """+CAMPUS_TODAY+")", Boolean.class,input.offeringCode(),input.instructorId());
    }

    public boolean save(UUID id, Slot input, String actor) {
        if (input.revision()==null) {
            return jdbc.update("""
                    INSERT INTO weekly_timetable_slot
                        (id,offering_code,instructor_id,weekday,start_time,end_time,room,active,created_by,updated_by)
                    VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
                    """,id,input.offeringCode(),input.instructorId(),input.weekday(),input.startTime(),input.endTime(),
                    input.room().strip(),input.active(),actor,actor)==1;
        }
        return jdbc.update("""
                UPDATE weekly_timetable_slot SET offering_code=?,instructor_id=?,weekday=?,start_time=?,end_time=?,
                    room=?,active=?,revision=revision+1,updated_by=? WHERE id=? AND revision=?
                """,input.offeringCode(),input.instructorId(),input.weekday(),input.startTime(),input.endTime(),
                input.room().strip(),input.active(),actor,id,input.revision())==1;
    }

    public boolean hasConflict(UUID slot) {
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM weekly_timetable_slot w
                    JOIN course_offering o ON o.code=w.offering_code JOIN academic_term t ON t.code=o.term_code
                    CROSS JOIN LATERAL (
                """+SLOT_DATES+"""
                    ) dates JOIN academic_session s ON s.starts_at<dates.ends_at AND s.ends_at>dates.starts_at
                    WHERE w.id=? AND s.weekly_slot_id IS DISTINCT FROM w.id AND s.state<>'CANCELLED'
                    AND (s.cohort_code=o.cohort_code OR s.instructor_id=w.instructor_id OR lower(s.room)=lower(w.room)))
                """,Boolean.class,slot);
    }

    public void updateOccurrences(UUID slot, boolean active, String actor) {
        jdbc.update("""
                DELETE FROM academic_session WHERE weekly_slot_id=? AND state='SCHEDULED' AND starts_at>CURRENT_TIMESTAMP
                """,slot);
        if (!active) return;
        jdbc.update("""
                INSERT INTO academic_session (id,offering_code,instructor_id,cohort_code,room,starts_at,ends_at,
                    weekly_slot_id,created_by,updated_by)
                SELECT gen_random_uuid(),w.offering_code,w.instructor_id,o.cohort_code,w.room,dates.starts_at,dates.ends_at,
                    w.id,?,? FROM weekly_timetable_slot w
                JOIN course_offering o ON o.code=w.offering_code JOIN academic_term t ON t.code=o.term_code
                CROSS JOIN LATERAL (
                """+SLOT_DATES+"""
                ) dates WHERE w.id=? ON CONFLICT (weekly_slot_id,starts_at) DO NOTHING
                """,actor,actor,slot);
    }

    public List<Map<String,Object>> attendanceSummary(UUID student) {
        return jdbc.queryForList("""
                WITH learner_sessions AS (
                    SELECT o.code AS offering_code,o.term_code,s.id,
                        (s.starts_at AT TIME ZONE 'Asia/Kolkata')::date AS class_on,m.mark,
                        (s.state='SUBMITTED' OR m.session_id IS NOT NULL OR EXISTS (
                            SELECT 1 FROM attendance_records recorded WHERE recorded.session_id=s.id)) AS conducted
                    FROM academic_enrollment e JOIN course_offering o ON o.code=e.offering_code
                    JOIN academic_session s ON s.offering_code=o.code AND s.state<>'CANCELLED'
                        AND (s.starts_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN e.starts_on AND e.ends_on
                    LEFT JOIN attendance_records m ON m.session_id=s.id AND m.student_id=e.student_id
                    WHERE e.student_id=?
                ), term_days AS (
                    SELECT term_code,count(DISTINCT class_on) AS planned_days,
                        count(DISTINCT class_on) FILTER (WHERE conducted) AS conducted_days
                    FROM learner_sessions GROUP BY term_code
                )
                SELECT o.code AS offering_code,o.name AS course,t.code AS term_code,t.name AS term,t.semester_number,
                    t.starts_on::text AS term_starts,t.ends_on::text AS term_ends,
                    (t.attendance_closed_at IS NOT NULL) AS archived,
                    COALESCE(d.planned_days,0) AS planned_days,COALESCE(d.conducted_days,0) AS conducted_days,
                    count(s.id) AS planned,count(s.id) FILTER (WHERE s.conducted) AS conducted,
                    count(s.id) FILTER (WHERE s.mark='PRESENT') AS present,
                    count(s.id) FILTER (WHERE s.mark='ABSENT') AS absent,
                    max(s.class_on) FILTER (WHERE s.mark IS NOT NULL)::text AS last_attendance_on
                FROM academic_enrollment e JOIN course_offering o ON o.code=e.offering_code
                JOIN academic_term t ON t.code=o.term_code
                LEFT JOIN learner_sessions s ON s.offering_code=o.code
                LEFT JOIN term_days d ON d.term_code=t.code
                WHERE e.student_id=?
                GROUP BY o.code,t.code,d.planned_days,d.conducted_days ORDER BY t.starts_on DESC,o.name
                """,student,student);
    }

    public List<Map<String,Object>> holidays(java.time.LocalDate start, java.time.LocalDate end) {
        return jdbc.queryForList("""
                SELECT holiday_on::text AS event_on,name AS title,source
                FROM campus_festival_holiday WHERE holiday_on>=? AND holiday_on<? ORDER BY holiday_on,name
                """,start,end);
    }

    public List<Map<String,Object>> attendanceTerms() {
        return jdbc.queryForList("""
                SELECT t.code,t.name,t.semester_number,t.ends_on::text,t.attendance_closed_at,
                    t.ends_on < (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date AS ended
                FROM academic_term t ORDER BY t.ends_on DESC,t.code
                """);
    }

    public boolean unresolved(String term) {
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM academic_session s JOIN course_offering o ON o.code=s.offering_code
                WHERE o.term_code=? AND (
                    (s.state='SCHEDULED' AND (s.attendance_confirmed_at IS NOT NULL
                        OR EXISTS (SELECT 1 FROM attendance_mark m WHERE m.session_id=s.id)))
                    OR EXISTS (SELECT 1 FROM attendance_report r WHERE r.session_id=s.id AND r.decision='OPEN')))
                """,Boolean.class,term);
    }

    public boolean archive(String term, UUID actor) {
        int changed=jdbc.update("""
                UPDATE academic_term SET attendance_closed_at=CURRENT_TIMESTAMP,attendance_closed_by=?,updated_by=?
                WHERE code=? AND attendance_closed_at IS NULL AND ends_on < (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date
                """,actor.toString(),actor.toString(),term);
        if (changed!=1) return false;
        jdbc.update("""
                WITH moved AS (
                    DELETE FROM attendance_mark m USING academic_session s,course_offering o
                    WHERE m.session_id=s.id AND s.offering_code=o.code AND o.term_code=? RETURNING m.*
                )
                INSERT INTO attendance_mark_archive (session_id,student_id,mark,submitted_mark,revision,
                    created_by,updated_by,created_at,updated_at)
                SELECT session_id,student_id,mark,submitted_mark,revision,created_by,updated_by,created_at,updated_at FROM moved
                """,term);
        return true;
    }
}
