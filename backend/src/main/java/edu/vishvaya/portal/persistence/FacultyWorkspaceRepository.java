package edu.vishvaya.portal.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class FacultyWorkspaceRepository {
    private final JdbcTemplate jdbc;

    public FacultyWorkspaceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String,Object> profile(UUID actor) {
        return jdbc.queryForMap("""
                SELECT a.display_name,a.login,d.name AS department,p.bio,p.interests,p.publications,p.research,p.patents,
                    p.photo_data IS NOT NULL AS has_photo,p.updated_at AS photo_version
                FROM portal_account a LEFT JOIN faculty_profile f ON f.account_id=a.id AND f.active
                LEFT JOIN academic_department d ON d.code=f.department_code
                LEFT JOIN faculty_portfolio p ON p.account_id=a.id WHERE a.id=?
                """,actor);
    }

    public void saveProfile(UUID actor,String bio,String interests,String publications,String research,String patents) {
        jdbc.update("""
                INSERT INTO faculty_portfolio(account_id,bio,interests,publications,research,patents,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?)
                ON CONFLICT (account_id) DO UPDATE SET bio=excluded.bio,interests=excluded.interests,
                    publications=excluded.publications,research=excluded.research,patents=excluded.patents,updated_by=excluded.updated_by
                """,actor,bio,interests,publications,research,patents,actor.toString(),actor.toString());
    }

    public Optional<byte[]> photo(UUID actor) {
        return jdbc.query("SELECT photo_data FROM faculty_portfolio WHERE account_id=? AND photo_data IS NOT NULL",
                (rs,n)->rs.getBytes(1),actor).stream().findFirst();
    }

    public void savePhoto(UUID actor,byte[] data) {
        jdbc.update("""
                INSERT INTO faculty_portfolio(account_id,photo_data,created_by,updated_by) VALUES (?,?,?,?)
                ON CONFLICT (account_id) DO UPDATE SET photo_data=excluded.photo_data,updated_by=excluded.updated_by
                """,actor,data,actor.toString(),actor.toString());
    }

    public List<Map<String,Object>> calendar(UUID actor,String offering,LocalDate month) {
        return jdbc.queryForList("""
                SELECT s.id,s.starts_at,s.ends_at,s.room,s.state,(s.starts_at AT TIME ZONE 'Asia/Kolkata')::date::text AS day,
                    t.attendance_closed_at IS NOT NULL AS archived
                FROM academic_session s JOIN course_offering o ON o.code=s.offering_code
                JOIN academic_term t ON t.code=o.term_code
                WHERE s.instructor_id=? AND s.offering_code=? AND s.state<>'CANCELLED'
                  AND s.starts_at>=(?::date::timestamp AT TIME ZONE 'Asia/Kolkata')
                  AND s.starts_at<(?::date::timestamp AT TIME ZONE 'Asia/Kolkata')
                ORDER BY s.starts_at,s.id
                """,actor,offering,month,month.plusMonths(1));
    }

    public List<Map<String,Object>> monthlyRoster(UUID actor,String offering,LocalDate month) {
        return jdbc.queryForList("""
                WITH sessions AS (
                    SELECT s.id,(s.starts_at AT TIME ZONE 'Asia/Kolkata')::date AS day,s.state
                    FROM academic_session s
                    WHERE s.instructor_id=? AND s.offering_code=? AND s.state<>'CANCELLED'
                      AND s.starts_at>=(?::date::timestamp AT TIME ZONE 'Asia/Kolkata')
                      AND s.starts_at<(?::date::timestamp AT TIME ZONE 'Asia/Kolkata')
                ), roster AS (
                    SELECT s.id,e.student_id FROM sessions s JOIN academic_enrollment e
                      ON e.offering_code=? AND s.day BETWEEN e.starts_on AND e.ends_on
                    JOIN student_profile p ON p.account_id=e.student_id AND p.active
                    JOIN portal_account a ON a.id=e.student_id AND a.enabled AND a.role='STUDENT'
                    WHERE s.state='SCHEDULED'
                    UNION
                    SELECT s.id,m.student_id FROM sessions s JOIN attendance_records m ON m.session_id=s.id
                )
                SELECT r.id AS session_id,r.student_id,p.name AS student,p.enrollment_number,m.mark
                FROM roster r JOIN student_profile p ON p.account_id=r.student_id
                LEFT JOIN attendance_records m ON m.session_id=r.id AND m.student_id=r.student_id
                ORDER BY p.enrollment_number NULLS LAST,p.name
                """,actor,offering,month,month.plusMonths(1),offering);
    }

    public List<Map<String,Object>> duties(UUID faculty) {
        return jdbc.queryForList("""
                SELECT e.id,e.title,o.name AS course,e.starts_at,e.ends_at,e.room,e.state,e.kind,e.assessment,
                    t.semester_number,g.name AS cohort,d.name AS department
                FROM exam_duty duty JOIN college_exam e ON e.id=duty.exam_id
                JOIN course_offering o ON o.code=e.offering_code JOIN academic_term t ON t.code=o.term_code
                JOIN college_cohort g ON g.code=o.cohort_code JOIN college_program p ON p.code=g.program_code
                JOIN academic_department d ON d.code=p.department_code
                WHERE duty.account_id=? AND duty.active AND e.state IN ('SCHEDULED','RELEASED')
                ORDER BY e.starts_at,e.id
                """,faculty);
    }

    public List<Map<String,Object>> assignedInvigilators(UUID exam) {
        return jdbc.queryForList("""
                SELECT a.id,a.display_name FROM exam_duty d JOIN portal_account a ON a.id=d.account_id
                WHERE d.exam_id=? AND d.active ORDER BY a.display_name,a.id
                """,exam);
    }

    public boolean conflicts(UUID exam,UUID faculty) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM college_exam target JOIN college_exam other
                      ON other.id<>target.id AND other.state IN ('DRAFT','SCHEDULED')
                      AND other.starts_at<target.ends_at AND other.ends_at>target.starts_at
                    JOIN exam_duty d ON d.exam_id=other.id AND d.active AND d.account_id=?
                    WHERE target.id=?
                )
                """,Boolean.class,faculty,exam));
    }

    public void saveDuty(UUID exam,UUID faculty,boolean active,UUID admin) {
        jdbc.update("""
                INSERT INTO exam_duty(exam_id,account_id,active,created_by,updated_by) VALUES (?,?,?,?,?)
                ON CONFLICT (exam_id,account_id) DO UPDATE SET active=excluded.active,updated_by=excluded.updated_by
                """,exam,faculty,active,admin.toString(),admin.toString());
    }
}
