package edu.vishvaya.portal.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class StudentWorkspaceRepository {
    private final JdbcTemplate jdbc;

    public StudentWorkspaceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> profile(UUID student) {
        return jdbc.queryForMap("""
                SELECT a.login,a.display_name,a.email,a.mobile_number,
                    s.code AS student_code,COALESCE(s.enrollment_number,s.code) AS enrollment_number,
                    s.date_of_birth::text,g.name AS cohort,p.name AS program,
                    d.name AS department,d.code AS department_code,
                    advisor.display_name AS advisor,advisor.email AS advisor_email,
                    portfolio.bio,(portfolio.photo_data IS NOT NULL) AS has_photo,
                    portfolio.updated_at AS photo_version
                FROM portal_account a
                LEFT JOIN student_profile s ON s.account_id=a.id AND s.active
                LEFT JOIN college_cohort g ON g.code=s.cohort_code
                LEFT JOIN college_program p ON p.code=g.program_code
                LEFT JOIN academic_department d ON d.code=p.department_code
                LEFT JOIN portal_account advisor ON advisor.id=s.advisor_account_id AND advisor.enabled AND advisor.role='FACULTY'
                LEFT JOIN student_portfolio portfolio ON portfolio.account_id=a.id
                WHERE a.id=?
                """, student);
    }

    public List<Map<String, Object>> curriculum(UUID student) {
        return jdbc.queryForList("""
                SELECT t.code AS term_code,t.name AS term,t.semester_number,
                    t.starts_on::text AS term_starts,t.ends_on::text AS term_ends,
                    e.starts_on::text AS enrolled_from,e.ends_on::text AS enrolled_until,
                    o.name AS course,o.code AS offering_code,c.code AS course_code,c.course_kind
                FROM academic_enrollment e
                JOIN course_offering o ON o.code=e.offering_code
                JOIN academic_term t ON t.code=o.term_code
                JOIN college_course c ON c.code=o.course_code
                WHERE e.student_id=?
                ORDER BY t.starts_on,t.code,c.course_kind NULLS LAST,o.name
                """, student);
    }

    public Optional<byte[]> photo(UUID student) {
        return jdbc.query("SELECT photo_data FROM student_portfolio WHERE account_id=? AND photo_data IS NOT NULL",
                (rs, row) -> rs.getBytes(1), student).stream().findFirst();
    }

    public void saveBio(UUID student, String bio) {
        jdbc.update("""
                INSERT INTO student_portfolio (account_id,bio,created_by,updated_by) VALUES (?,?,?,?)
                ON CONFLICT (account_id) DO UPDATE SET bio=EXCLUDED.bio,updated_by=EXCLUDED.updated_by
                """, student, bio, student.toString(), student.toString());
    }

    public void savePhoto(UUID student, byte[] photo) {
        jdbc.update("""
                INSERT INTO student_portfolio (account_id,photo_data,created_by,updated_by) VALUES (?,?,?,?)
                ON CONFLICT (account_id) DO UPDATE SET photo_data=EXCLUDED.photo_data,updated_by=EXCLUDED.updated_by
                """, student, photo, student.toString(), student.toString());
    }

    public void removePhoto(UUID student) {
        jdbc.update("UPDATE student_portfolio SET photo_data=NULL,updated_by=? WHERE account_id=?", student.toString(), student);
    }
}
