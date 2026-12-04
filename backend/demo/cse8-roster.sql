-- Add nine fictional classmates to the existing CSE semester-eight demo.
CREATE TEMP TABLE cse8_demo_anchor ON COMMIT DROP AS
SELECT s.account_id,s.cohort_code
FROM student_profile s JOIN portal_account a ON a.id=s.account_id
WHERE s.code='demo-profile-4' AND a.login='demo.student.year4'
  AND s.created_by='SYSTEM' AND a.created_by='SYSTEM';

DO $$
BEGIN
    IF (SELECT count(*) FROM cse8_demo_anchor)<>1 OR EXISTS (
        SELECT 1 FROM cse8_demo_people p JOIN portal_account a ON a.login='demo.student.cse8.'||p.number
        WHERE a.role<>'STUDENT' OR a.created_by<>'SYSTEM'
    ) THEN
        RAISE EXCEPTION 'Expected the seeded local CSE semester-eight cohort and synthetic classmates';
    END IF;
END $$;

INSERT INTO portal_account(id,login,display_name,password_hash,role,created_by,updated_by)
SELECT gen_random_uuid(),'demo.student.cse8.'||number,name,password_hash,'STUDENT','SYSTEM','SYSTEM'
FROM cse8_demo_people ON CONFLICT (login) DO NOTHING;

INSERT INTO student_profile(code,name,account_id,cohort_code,enrollment_number,created_by,updated_by)
SELECT 'demo-cse8-'||p.number,p.name,a.id,c.cohort_code,'VIT-DEMO-CSE-4'||p.number,'SYSTEM','SYSTEM'
FROM cse8_demo_people p JOIN portal_account a ON a.login='demo.student.cse8.'||p.number
CROSS JOIN cse8_demo_anchor c
ON CONFLICT (code) DO NOTHING;

CREATE TEMP TABLE cse8_demo_enrollments ON COMMIT DROP AS
SELECT s.account_id AS student_id,e.offering_code,e.starts_on,e.ends_on
FROM cse8_demo_anchor c JOIN academic_enrollment e ON e.student_id=c.account_id AND e.created_by='SYSTEM'
JOIN course_offering o ON o.code=e.offering_code AND o.term_code='demo-term-4'
    AND o.cohort_code=c.cohort_code AND o.created_by='SYSTEM'
JOIN student_profile s ON s.cohort_code=c.cohort_code AND s.created_by='SYSTEM'
JOIN cse8_demo_people p ON s.code='demo-cse8-'||p.number
JOIN portal_account a ON a.id=s.account_id AND a.login='demo.student.cse8.'||p.number AND a.created_by='SYSTEM';

INSERT INTO academic_enrollment(offering_code,student_id,starts_on,ends_on,created_by,updated_by)
SELECT offering_code,student_id,starts_on,ends_on,'SYSTEM','SYSTEM'
FROM cse8_demo_enrollments ON CONFLICT (offering_code,student_id) DO NOTHING;

INSERT INTO attendance_mark(session_id,student_id,mark,submitted_mark,created_by,updated_by)
SELECT s.id,e.student_id,m.mark,m.mark,'SYSTEM','SYSTEM'
FROM cse8_demo_enrollments e JOIN academic_session s ON s.offering_code=e.offering_code
CROSS JOIN LATERAL (
    SELECT CASE WHEN left(md5(s.id::text||e.student_id::text),1) IN ('0','1','2') THEN 'ABSENT' ELSE 'PRESENT' END AS mark
) m
WHERE s.state='SUBMITTED' AND s.created_by='SYSTEM' AND s.ends_at<=CURRENT_TIMESTAMP
 AND (s.starts_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN e.starts_on AND e.ends_on
ON CONFLICT (session_id,student_id) DO NOTHING;
