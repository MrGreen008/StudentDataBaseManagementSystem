-- Extend the local faculty demo with academic and invigilation assignments.
INSERT INTO course_offering(code,name,course_code,cohort_code,term_code,created_by,updated_by)
SELECT 'demo-ai6-cloud','Cloud Computing',c.code,g.code,t.code,'SYSTEM','SYSTEM'
FROM course_offering sample JOIN college_cohort g ON g.code=sample.cohort_code
JOIN academic_term t ON t.code=sample.term_code
CROSS JOIN college_course c
WHERE sample.code='tt-c-aids-6-1' AND sample.created_by='SYSTEM'
  AND c.code=(SELECT course_code FROM course_offering WHERE code='demo-offer-4-1' AND created_by='SYSTEM')
ON CONFLICT DO NOTHING;

INSERT INTO faculty_assignment(code,name,faculty_code,offering_code,created_by,updated_by)
SELECT 'neel-'||left(md5(o.code),15),o.name,f.code,o.code,'SYSTEM','SYSTEM'
FROM course_offering o CROSS JOIN faculty_profile f JOIN portal_account a ON a.id=f.account_id
WHERE a.login='demo.faculty.neel-kulkarni' AND a.created_by='SYSTEM' AND a.role='FACULTY'
  AND o.code IN ('demo-ai6-cloud','deg-o-3-6-3','deg-o-2-7-1') AND o.created_by='SYSTEM'
ON CONFLICT (faculty_code,offering_code) DO NOTHING;

UPDATE academic_session s SET instructor_id=a.id,updated_by='SYSTEM'
FROM portal_account a
WHERE a.login='demo.faculty.neel-kulkarni' AND a.role='FACULTY' AND a.created_by='SYSTEM'
  AND s.offering_code IN ('deg-o-3-6-3','deg-o-2-7-1')
  AND s.state='SCHEDULED' AND s.starts_at>CURRENT_TIMESTAMP AND s.revision=0
  AND s.created_by='SYSTEM' AND s.updated_by='SYSTEM' AND s.instructor_id<>a.id
  AND NOT EXISTS (
      SELECT 1 FROM academic_session other WHERE other.instructor_id=a.id AND other.state<>'CANCELLED'
        AND other.starts_at<s.ends_at AND other.ends_at>s.starts_at
  );

WITH ai_classes AS (
    SELECT o.code,o.cohort_code,a.id AS instructor_id,
           (d.day::date+time '14:00') AT TIME ZONE 'Asia/Kolkata' AS starts_at,
           (d.day::date+time '14:50') AT TIME ZONE 'Asia/Kolkata' AS ends_at
    FROM course_offering o JOIN academic_term t ON t.code=o.term_code
    CROSS JOIN portal_account a
    CROSS JOIN LATERAL generate_series(t.starts_on,t.ends_on,interval '1 day') d(day)
    WHERE o.code='demo-ai6-cloud' AND o.created_by='SYSTEM' AND a.login='demo.faculty.neel-kulkarni'
      AND a.role='FACULTY' AND a.created_by='SYSTEM' AND extract(isodow FROM d.day)=2
      AND NOT EXISTS (SELECT 1 FROM campus_festival_holiday h WHERE h.holiday_on=d.day::date)
)
INSERT INTO academic_session(id,offering_code,instructor_id,cohort_code,room,starts_at,ends_at,state,created_by,updated_by)
SELECT gen_random_uuid(),c.code,c.instructor_id,c.cohort_code,'AI & Data Science Seminar Room',
       c.starts_at,c.ends_at,'SCHEDULED','SYSTEM','SYSTEM'
FROM ai_classes c
WHERE c.starts_at>CURRENT_TIMESTAMP AND NOT EXISTS (
    SELECT 1 FROM academic_session s WHERE (s.instructor_id=c.instructor_id OR s.cohort_code=c.cohort_code)
      AND s.starts_at<c.ends_at AND s.ends_at>c.starts_at AND s.state<>'CANCELLED'
);

INSERT INTO exam_duty(exam_id,account_id,created_by,updated_by)
SELECT x.id,a.id,'SYSTEM','SYSTEM'
FROM (VALUES ('demo.faculty.neel-kulkarni','demo-offer-4-1'),
             ('demo.faculty.ananya-rao','demo-live-4-1')) AS sample(login,offering)
JOIN portal_account a ON a.login=sample.login AND a.role='FACULTY' AND a.created_by='SYSTEM'
JOIN college_exam x ON x.offering_code=sample.offering AND x.assessment='END_SEM'
  AND x.created_by='SYSTEM' AND x.state IN ('SCHEDULED','RELEASED')
ON CONFLICT (exam_id,account_id) DO NOTHING;
