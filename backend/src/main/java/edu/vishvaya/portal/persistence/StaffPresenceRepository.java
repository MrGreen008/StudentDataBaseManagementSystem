package edu.vishvaya.portal.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Optional;

@Repository
public class StaffPresenceRepository {
    private final JdbcTemplate jdbc;

    public StaffPresenceRepository(JdbcTemplate jdbc) {
        this.jdbc=jdbc;
    }

    public List<Map<String,Object>> directory(UUID account,String role,LocalDate date) {
        return jdbc.queryForList("""
                WITH viewer(id,role,day) AS (VALUES (?::uuid,?::text,?::date))
                SELECT a.id,a.display_name,a.role,f.department_code,
                    COALESCE((SELECT string_agg(DISTINCT o.name,', ' ORDER BY o.name)
                        FROM faculty_assignment fa JOIN course_offering o ON o.code=fa.offering_code
                        JOIN academic_term t ON t.code=o.term_code
                        WHERE fa.faculty_code=f.code AND fa.active AND o.active AND t.active AND v.day BETWEEN t.starts_on AND t.ends_on
                        AND (v.role<>'STUDENT' OR EXISTS (SELECT 1 FROM academic_enrollment e
                           WHERE e.student_id=v.id AND e.offering_code=o.code AND v.day BETWEEN e.starts_on AND e.ends_on))), '') AS subjects,
                    p.checked_in_at,p.checked_out_at,p.available_until::text,planned.state AS planned_state
                FROM viewer v JOIN portal_account a ON a.enabled AND a.role IN ('ADMIN','FACULTY')
                LEFT JOIN faculty_profile f ON f.account_id=a.id AND f.active
                LEFT JOIN LATERAL (
                    SELECT checked_in_at,CASE WHEN checked_out_at<=CURRENT_TIMESTAMP THEN checked_out_at END,
                        available_until FROM staff_presence
                    WHERE account_id=a.id AND campus_date=v.day AND checked_in_at<=CURRENT_TIMESTAMP
                    ORDER BY checked_in_at DESC,id LIMIT 1
                ) p(checked_in_at,checked_out_at,available_until) ON TRUE
                LEFT JOIN LATERAL (
                    SELECT state FROM faculty_availability
                    WHERE instructor_id=a.id AND state<>'WITHDRAWN' AND v.day BETWEEN starts_on AND ends_on
                    ORDER BY daily DESC,updated_at DESC,id LIMIT 1
                ) planned ON TRUE
                WHERE v.role='ADMIN' OR v.role='FACULTY' AND (a.id=v.id OR a.role='ADMIN')
                    OR v.role='STUDENT' AND a.role='FACULTY' AND (
                        EXISTS (SELECT 1 FROM student_profile s WHERE s.account_id=v.id AND s.active
                            AND s.advisor_account_id=a.id)
                        OR EXISTS (SELECT 1 FROM faculty_assignment fa JOIN academic_enrollment e
                            ON e.offering_code=fa.offering_code JOIN course_offering o ON o.code=e.offering_code
                            JOIN academic_term t ON t.code=o.term_code WHERE fa.faculty_code=f.code AND fa.active
                            AND o.active AND t.active AND e.student_id=v.id AND v.day BETWEEN e.starts_on AND e.ends_on))
                ORDER BY a.role,f.department_code,a.display_name
                """,account,role,date);
    }

    public List<Map<String,Object>> history(UUID account) {
        return jdbc.queryForList("""
                SELECT campus_date::text,checked_in_at,
                    CASE WHEN checked_out_at<=CURRENT_TIMESTAMP THEN checked_out_at END AS checked_out_at,available_until::text
                FROM staff_presence WHERE account_id=? AND checked_in_at<=CURRENT_TIMESTAMP
                ORDER BY checked_in_at DESC,id
                """,account);
    }

    public boolean checkIn(UUID id,UUID staff,LocalDate date,OffsetDateTime occurred,LocalTime until,String actor) {
        return jdbc.update("""
                INSERT INTO staff_presence(id,account_id,campus_date,checked_in_at,available_until,created_by,updated_by)
                SELECT ?,?,?,?,?,?,? WHERE NOT EXISTS (
                    SELECT 1 FROM staff_presence WHERE account_id=? AND campus_date=?
                    AND (checked_out_at IS NULL OR checked_out_at>?)
                ) ON CONFLICT DO NOTHING
                """,id,staff,date,occurred,until,actor,actor,staff,date,occurred)==1;
    }

    public boolean checkOut(UUID staff,LocalDate date,OffsetDateTime occurred,String actor) {
        return jdbc.update("""
                UPDATE staff_presence SET checked_out_at=?,updated_by=?
                WHERE account_id=? AND campus_date=? AND checked_out_at IS NULL AND checked_in_at<=?
                """,occurred,actor,staff,date,occurred)==1;
    }

    public boolean recordPunch(UUID id,UUID staff,String punch,OffsetDateTime occurred,LocalDate day,LocalTime until,
                               String reason,String source,String state,String actor) {
        return jdbc.update("""
                INSERT INTO staff_punch_request(id,account_id,punch,occurred_at,campus_date,available_until,
                    reason,source,state,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
                """,id,staff,punch,occurred,day,until,reason,source,state,actor,actor)==1;
    }

    public Optional<Map<String,Object>> punch(UUID id) {
        return jdbc.queryForList("""
                SELECT *,occurred_at AS punch_time FROM staff_punch_request WHERE id=? FOR UPDATE
                """,id).stream().findFirst();
    }

    public List<Map<String,Object>> punches(UUID staff,boolean admin) {
        return jdbc.queryForList("""
                SELECT r.id,r.account_id,r.punch,r.occurred_at,r.campus_date::text,r.available_until::text,r.reason,r.state,
                    r.decision_note,a.display_name
                FROM staff_punch_request r JOIN portal_account a ON a.id=r.account_id
                WHERE r.source='PORTAL' AND (? OR r.account_id=?)
                ORDER BY (r.state='PENDING') DESC,r.occurred_at DESC,r.id
                """,admin,staff);
    }

    public void review(UUID id,boolean approve,String note,UUID admin) {
        jdbc.update("""
                UPDATE staff_punch_request SET state=?,decision_note=?,reviewed_by=?,reviewed_at=CURRENT_TIMESTAMP,
                    updated_by=? WHERE id=?
                """,approve?"APPROVED":"DECLINED",note,admin,admin.toString(),id);
    }
}
