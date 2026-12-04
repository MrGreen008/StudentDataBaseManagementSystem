package edu.vishvaya.portal.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
public class CollegeRepository {
    private final JdbcTemplate jdbc;
    public CollegeRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Map<String, Object>> list(CollegeResource resource) {
        if (resource == CollegeResource.terms) {
            return jdbc.queryForList("""
                    SELECT code,name,starts_on::text,ends_on::text,active,created_by,updated_by,created_at,updated_at,semester_number
                    FROM academic_term ORDER BY code
                    """);
        }
        if (resource == CollegeResource.students) {
            return jdbc.queryForList("""
                    SELECT code,name,account_id,cohort_code,active,enrollment_number,date_of_birth::text,advisor_account_id,
                        created_by,updated_by,created_at,updated_at
                    FROM student_profile ORDER BY code
                    """);
        }
        return jdbc.queryForList("SELECT * FROM " + resource.table + " ORDER BY code");
    }

    public void save(CollegeResource resource, Map<String, Object> values, UUID actor) {
        // Table and column identifiers come exclusively from CollegeResource.
        List<String> fields = resource.fields.stream().filter(values::containsKey).toList();
        String columns = String.join(", ", fields);
        String parameters = fields.stream().map(field -> "?").collect(Collectors.joining(", "));
        String updates = fields.stream().filter(field -> !field.equals("code"))
                .map(field -> field + " = EXCLUDED." + field).collect(Collectors.joining(", "));
        var arguments = new java.util.ArrayList<Object>(fields.stream().map(values::get).toList());
        arguments.add(actor.toString());
        arguments.add(actor.toString());
        jdbc.update("INSERT INTO " + resource.table + " (" + columns + ", created_by, updated_by)"
                + " VALUES (" + parameters + ", ?, ?) ON CONFLICT (code) DO UPDATE SET "
                + updates + ", updated_by = EXCLUDED.updated_by", arguments.toArray());
    }

    public List<Map<String, Object>> student(UUID account) {
        return jdbc.queryForList("""
                SELECT s.code, s.name, c.code AS cohort, p.name AS program
                FROM student_profile s JOIN college_cohort c ON c.code = s.cohort_code
                JOIN college_program p ON p.code = c.program_code
                WHERE s.account_id = ? AND s.active
                """, account);
    }

    public List<Map<String, Object>> faculty(UUID account) {
        return jdbc.queryForList("""
                SELECT o.code,o.name,o.course_code,o.cohort_code,o.term_code,t.name AS term,t.semester_number,
                       g.name AS cohort,d.name AS department,t.starts_on::text,t.ends_on::text
                FROM faculty_profile f JOIN faculty_assignment a ON a.faculty_code = f.code
                JOIN course_offering o ON o.code = a.offering_code
                JOIN academic_term t ON t.code=o.term_code
                JOIN college_cohort g ON g.code=o.cohort_code
                JOIN college_program p ON p.code=g.program_code
                JOIN academic_department d ON d.code=p.department_code
                WHERE f.account_id = ? AND f.active AND a.active AND o.active ORDER BY o.code
                """, account);
    }
}
