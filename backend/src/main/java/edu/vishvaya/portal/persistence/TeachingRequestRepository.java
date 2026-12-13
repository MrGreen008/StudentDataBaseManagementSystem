package edu.vishvaya.portal.persistence;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TeachingRequestRepository {
    private static final String OFFERINGS = """
            FROM course_offering o JOIN college_course c ON c.code=o.course_code
            JOIN academic_department d ON d.code=c.department_code
            JOIN college_cohort g ON g.code=o.cohort_code
            JOIN academic_term t ON t.code=o.term_code
            """;
    private static final String ACTIVE_OFFERING = """
            o.active AND c.active AND g.active AND t.active
            AND t.ends_on >= (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date
            """;
    private final JdbcTemplate jdbc;

    public TeachingRequestRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> choices(UUID faculty) {
        return jdbc.queryForList("""
                SELECT o.code, c.name AS course, d.name AS department, d.code AS department_code,
                       g.name AS cohort, t.name AS term
                """ + OFFERINGS + " WHERE " + ACTIVE_OFFERING + """
                 AND NOT EXISTS (SELECT 1 FROM faculty_assignment a JOIN faculty_profile f ON f.code=a.faculty_code
                     WHERE f.account_id=? AND f.active AND a.offering_code=o.code AND a.active)
                 AND NOT EXISTS (SELECT 1 FROM teaching_request r
                     WHERE r.faculty_id=? AND r.offering_code=o.code AND r.status='PENDING')
                ORDER BY d.name,c.name,t.starts_on,g.name,o.code
                """, faculty, faculty);
    }

    public List<Map<String, Object>> requests(UUID faculty) {
        String sql = """
                SELECT r.id, r.offering_code, r.status, a.display_name AS faculty, c.name AS course,
                       d.name AS department, g.name AS cohort, t.name AS term
                """ + OFFERINGS + """
                JOIN teaching_request r ON r.offering_code=o.code JOIN portal_account a ON a.id=r.faculty_id
                """;
        String order = " ORDER BY (r.status='PENDING') DESC,r.created_at DESC,r.id";
        return faculty == null ? jdbc.queryForList(sql + order)
                : jdbc.queryForList(sql + " WHERE r.faculty_id=?" + order, faculty);
    }

    public Map<String, Object> lockRequest(UUID id) {
        return jdbc.queryForList("SELECT faculty_id,offering_code,status FROM teaching_request WHERE id=? FOR UPDATE", id)
                .stream().findFirst().orElse(Map.of());
    }

    public String lockEligibleOffering(String offering) {
        return jdbc.query("""
                SELECT c.department_code
                """ + OFFERINGS + " WHERE o.code=? AND " + ACTIVE_OFFERING + " FOR SHARE OF o,c,g,t",
                (rs, row) -> rs.getString("department_code"), offering).stream().findFirst().orElse(null);
    }

    public String lockFaculty(UUID faculty) {
        return jdbc.query("""
                SELECT display_name FROM portal_account WHERE id=? AND role='FACULTY' AND enabled
                  AND NOT password_change_required FOR UPDATE
                """, (rs, row) -> rs.getString("display_name"), faculty).stream().findFirst().orElse(null);
    }

    public boolean assigned(UUID faculty, String offering) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM faculty_assignment a JOIN faculty_profile f ON f.code=a.faculty_code
                    WHERE f.account_id=? AND f.active AND a.offering_code=? AND a.active)
                """, Boolean.class, faculty, offering));
    }

    public boolean submit(UUID faculty, String offering) {
        return jdbc.update("""
                INSERT INTO teaching_request (id,faculty_id,offering_code,created_by,updated_by)
                VALUES (?,?,?,?,?) ON CONFLICT (faculty_id,offering_code) WHERE status='PENDING' DO NOTHING
                """, UUID.randomUUID(), faculty, offering, faculty.toString(), faculty.toString()) == 1;
    }

    public String profile(UUID faculty, String name, String department, String actor) {
        jdbc.update("""
                INSERT INTO faculty_profile (code,name,account_id,department_code,created_by,updated_by)
                VALUES (?,?,?,?,?,?) ON CONFLICT (account_id) DO NOTHING
                """, newCode("F"), name, faculty, department, actor, actor);
        return jdbc.query("""
                SELECT code FROM faculty_profile WHERE account_id=? AND active FOR UPDATE
                """, (rs, row) -> rs.getString("code"), faculty).stream().findFirst().orElse(null);
    }

    public void assign(String facultyCode, String offering, String name, String actor) {
        jdbc.update("""
                INSERT INTO faculty_assignment (code,name,faculty_code,offering_code,created_by,updated_by)
                VALUES (?,?,?,?,?,?) ON CONFLICT (faculty_code,offering_code)
                DO UPDATE SET active=TRUE,updated_by=EXCLUDED.updated_by WHERE NOT faculty_assignment.active
                """, newCode("A"), name, facultyCode, offering, actor, actor);
    }

    public void decide(UUID id, boolean approved, String actor) {
        jdbc.update("UPDATE teaching_request SET status=?,updated_by=? WHERE id=?",
                approved ? "APPROVED" : "DECLINED", actor, id);
    }

    private static String newCode(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 19);
    }
}
