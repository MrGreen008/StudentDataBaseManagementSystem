-- Executed by ProvisionTeachingDemo inside one transaction on local demo data.
CREATE TEMP TABLE demo_cohort_papers ON COMMIT DROP AS
SELECT r.*,s.account_id AS student_id,s.code AS student_code,o.cohort_code,o.term_code,o.name AS course,
       c.department_code,t.starts_on,t.ends_on
FROM demo_roster_input r JOIN course_offering o ON o.code=r.offering
JOIN college_course c ON c.code=o.course_code JOIN academic_term t ON t.code=o.term_code
JOIN academic_enrollment e ON e.offering_code=o.code
JOIN student_profile s ON s.account_id=e.student_id JOIN portal_account a ON a.id=e.student_id
WHERE o.created_by='SYSTEM' AND e.created_by='SYSTEM' AND t.attendance_closed_at IS NULL
  AND ((s.code='demo-profile-3' AND a.login='demo.student.year3' AND o.term_code='demo-term-3')
    OR (s.code='demo-profile-4' AND a.login='demo.student.year4' AND o.term_code='demo-term-4'));

DO $$
BEGIN
    IF (SELECT count(*) FROM demo_cohort_papers)<>(SELECT count(*) FROM demo_roster_input)
       OR EXISTS (
           SELECT 1 FROM demo_cohort_papers p JOIN academic_enrollment e ON e.offering_code=p.offering
           WHERE e.student_id<>p.student_id AND NOT (
               p.student_code='demo-profile-4' AND e.created_by='SYSTEM' AND EXISTS (
                   SELECT 1 FROM student_profile s JOIN portal_account a ON a.id=s.account_id
                   WHERE s.account_id=e.student_id AND s.cohort_code=p.cohort_code AND s.created_by='SYSTEM'
                     AND s.code ~ '^demo-cse8-0[1-9]$' AND a.login='demo.student.cse8.'||right(s.code,2)
                     AND a.role='STUDENT' AND a.created_by='SYSTEM'
               )
           )
       )
       OR EXISTS (
           SELECT 1 FROM demo_roster_input r JOIN portal_account a ON a.login=r.login
           WHERE a.role<>'FACULTY' OR a.created_by<>'SYSTEM' OR NOT a.enabled
       ) THEN
        RAISE EXCEPTION 'Expected the original two local demo cohorts and exclusively synthetic teaching accounts';
    END IF;
END;
$$;

-- Give existing placeholder accounts ordinary fictional display names. Keep their IDs and logins.
WITH names AS (
    SELECT id,(row_number() OVER (ORDER BY login)-1)::int AS position
    FROM portal_account WHERE login LIKE 'demo.schedule.%' AND role='FACULTY' AND created_by='SYSTEM'
), pool AS (
    SELECT ARRAY['Aarav','Aditi','Akash','Avni','Dev','Diya','Gauri','Ira','Jai','Kiran','Manav','Meera','Om','Rhea','Vivek'] AS given,
           ARRAY['Bendre','Gokhale','Jadhav','Kamble','Karnik','Nadkarni','Pandey','Paranjape','Sane','Shinde'] AS family
)
UPDATE portal_account a SET display_name=pool.given[1+mod(n.position,cardinality(pool.given))]
    ||' '||pool.family[1+mod(n.position/cardinality(pool.given),cardinality(pool.family))],updated_by='SYSTEM'
FROM names n CROSS JOIN pool WHERE a.id=n.id AND a.display_name LIKE 'Demo faculty · %';

UPDATE faculty_profile f SET name=a.display_name,updated_by='SYSTEM'
FROM portal_account a WHERE f.account_id=a.id AND a.login LIKE 'demo.schedule.%'
  AND a.created_by='SYSTEM' AND f.created_by='SYSTEM' AND f.name LIKE 'Demo faculty · %';

INSERT INTO portal_account(id,login,display_name,password_hash,role,password_change_required,created_by,updated_by)
SELECT gen_random_uuid(),p.login,p.display_name,p.password_hash,'FACULTY',true,'SYSTEM','SYSTEM'
FROM demo_cohort_papers p ON CONFLICT (login) DO NOTHING;

INSERT INTO faculty_profile(code,name,account_id,department_code,created_by,updated_by)
SELECT 'fac-'||left(md5(p.login),16),p.display_name,a.id,p.department_code,'SYSTEM','SYSTEM'
FROM demo_cohort_papers p JOIN portal_account a ON a.login=p.login
ON CONFLICT (account_id) DO NOTHING;

CREATE TEMP TABLE demo_named_papers ON COMMIT DROP AS
SELECT p.*,a.id AS instructor_id,f.code AS faculty_code
FROM demo_cohort_papers p JOIN portal_account a ON a.login=p.login
JOIN faculty_profile f ON f.account_id=a.id AND f.active;

-- Align original synthetic enrollments with the term before backfilling the early classes.
UPDATE academic_enrollment e SET starts_on=p.starts_on,updated_by='SYSTEM'
FROM demo_named_papers p WHERE e.offering_code=p.offering AND e.student_id=p.student_id
  AND e.created_by='SYSTEM' AND e.updated_by='SYSTEM' AND e.revision=0 AND e.starts_on>p.starts_on;

UPDATE faculty_assignment t SET active=false,updated_by='SYSTEM'
FROM demo_named_papers p,faculty_profile old_profile,portal_account old_account
WHERE t.offering_code=p.offering AND t.faculty_code=old_profile.code AND old_profile.account_id=old_account.id
  AND (old_account.login='demo.instructor' OR old_account.login LIKE 'demo.schedule.%')
  AND t.created_by='SYSTEM' AND t.updated_by='SYSTEM' AND t.active;

INSERT INTO faculty_assignment(code,name,faculty_code,offering_code,created_by,updated_by)
SELECT 'named-'||left(md5(offering),14),course,faculty_code,offering,'SYSTEM','SYSTEM'
FROM demo_named_papers ON CONFLICT (faculty_code,offering_code) DO NOTHING;

UPDATE student_profile s SET advisor_account_id=p.instructor_id,updated_by='SYSTEM'
FROM demo_named_papers p,portal_account old_adviser
WHERE s.account_id=p.student_id AND s.advisor_account_id=old_adviser.id AND old_adviser.login='demo.instructor'
  AND p.offering IN ('demo-live-4-1','demo-offer-3-1');

UPDATE weekly_timetable_slot w SET instructor_id=p.instructor_id,updated_by='SYSTEM'
FROM demo_named_papers p WHERE w.offering_code=p.offering AND w.instructor_id<>p.instructor_id
  AND w.created_by='SYSTEM' AND w.updated_by='SYSTEM' AND w.revision=0;

UPDATE academic_session s SET instructor_id=p.instructor_id,updated_by='SYSTEM'
FROM demo_named_papers p WHERE s.offering_code=p.offering AND s.instructor_id<>p.instructor_id
  AND s.created_by='SYSTEM' AND s.updated_by='SYSTEM' AND s.revision=0;

CREATE TEMP TABLE demo_class_days ON COMMIT DROP AS
WITH term_windows AS (
    SELECT DISTINCT p.term_code,p.starts_on+21 AS first_day,
           LEAST(p.ends_on,COALESCE((
               SELECT min((x.starts_at AT TIME ZONE 'Asia/Kolkata')::date)-1
               FROM college_exam x JOIN course_offering o ON o.code=x.offering_code
               WHERE o.term_code=p.term_code AND x.assessment='END_SEM' AND x.state IN ('SCHEDULED','RELEASED')
           ),p.ends_on-18)) AS last_day
    FROM demo_named_papers p
), breaks AS (
    SELECT DISTINCT o.term_code,
        CASE WHEN x.assessment='RE_MIDTERM' THEN (x.starts_at AT TIME ZONE 'Asia/Kolkata')::date
             ELSE date_trunc('week',x.starts_at AT TIME ZONE 'Asia/Kolkata')::date END AS starts,
        CASE WHEN x.assessment='RE_MIDTERM' THEN 0 ELSE 4 END AS span
    FROM college_exam x JOIN course_offering o ON o.code=x.offering_code
    JOIN term_windows t ON t.term_code=o.term_code
    WHERE x.assessment IN ('MIDTERM_1','MIDTERM_2','RE_MIDTERM') AND x.state IN ('SCHEDULED','RELEASED')
)
SELECT t.term_code,d.day::date AS class_on
FROM term_windows t CROSS JOIN LATERAL generate_series(t.first_day,t.last_day,interval '1 day') AS d(day)
WHERE extract(isodow FROM d.day) BETWEEN 1 AND 5
  AND NOT EXISTS (SELECT 1 FROM campus_festival_holiday h WHERE h.holiday_on=d.day::date)
  AND NOT EXISTS (SELECT 1 FROM breaks b WHERE b.term_code=t.term_code AND d.day::date BETWEEN b.starts AND b.starts+b.span);

UPDATE academic_session s SET state='CANCELLED',updated_by='SYSTEM'
FROM demo_named_papers p
WHERE s.offering_code=p.offering AND s.created_by='SYSTEM' AND s.updated_by='SYSTEM' AND s.revision=0
  AND s.state<>'CANCELLED' AND NOT EXISTS (
      SELECT 1 FROM demo_class_days d WHERE d.term_code=p.term_code
        AND d.class_on=(s.starts_at AT TIME ZONE 'Asia/Kolkata')::date
  )
  AND NOT EXISTS (SELECT 1 FROM attendance_report r WHERE r.session_id=s.id)
  AND NOT EXISTS (SELECT 1 FROM attendance_mark m WHERE m.session_id=s.id
                    AND (m.revision>0 OR m.created_by<>'SYSTEM' OR m.updated_by<>'SYSTEM'));

WITH lesson_times AS (
    SELECT p.offering,p.cohort_code,w.id AS slot,w.instructor_id,w.room,
           (d.class_on+w.start_time) AT TIME ZONE 'Asia/Kolkata' AS starts_at,
           (d.class_on+w.end_time) AT TIME ZONE 'Asia/Kolkata' AS ends_at
    FROM demo_named_papers p JOIN demo_class_days d ON d.term_code=p.term_code
    JOIN weekly_timetable_slot w ON w.offering_code=p.offering AND w.active
        AND w.instructor_id=p.instructor_id AND w.weekday=extract(isodow FROM d.class_on)
)
INSERT INTO academic_session(id,offering_code,instructor_id,cohort_code,room,starts_at,ends_at,state,
                             weekly_slot_id,created_by,updated_by)
SELECT gen_random_uuid(),l.offering,l.instructor_id,l.cohort_code,l.room,l.starts_at,l.ends_at,
       CASE WHEN l.ends_at<=CURRENT_TIMESTAMP THEN 'SUBMITTED' ELSE 'SCHEDULED' END,l.slot,'SYSTEM','SYSTEM'
FROM lesson_times l WHERE NOT EXISTS (
    SELECT 1 FROM academic_session s WHERE s.state<>'CANCELLED'
      AND s.starts_at<l.ends_at AND s.ends_at>l.starts_at
      AND (s.cohort_code=l.cohort_code OR s.instructor_id=l.instructor_id OR lower(s.room)=lower(l.room))
) ON CONFLICT (weekly_slot_id,starts_at) DO NOTHING;

UPDATE academic_session s SET state='SUBMITTED',updated_by='SYSTEM'
FROM demo_named_papers p WHERE s.offering_code=p.offering AND s.created_by='SYSTEM' AND s.updated_by='SYSTEM'
  AND s.revision=0 AND s.state='SCHEDULED' AND s.ends_at<=CURRENT_TIMESTAMP;

WITH past AS (
    SELECT p.offering,p.student_id,p.target_attendance,p.student_code,s.id,m.mark,
           (m.session_id IS NULL OR (m.created_by='SYSTEM' AND m.updated_by='SYSTEM' AND m.revision=0
            AND NOT EXISTS (SELECT 1 FROM attendance_report r WHERE r.session_id=s.id))) AS writable,
           md5(p.offering||s.starts_at::text) AS mark_order
    FROM demo_named_papers p JOIN academic_session s ON s.offering_code=p.offering AND s.state='SUBMITTED'
    LEFT JOIN attendance_mark m ON m.session_id=s.id AND m.student_id=p.student_id
    WHERE s.ends_at<=CURRENT_TIMESTAMP AND s.created_by='SYSTEM'
), distribution AS (
    SELECT past.*,count(*) OVER semester_course AS total,
           count(*) FILTER (WHERE NOT writable AND mark='PRESENT') OVER semester_course AS preserved_present,
           count(*) FILTER (WHERE writable) OVER (PARTITION BY offering ORDER BY mark_order,id) AS writable_order
    FROM past WINDOW semester_course AS (PARTITION BY offering)
), marks AS (
    SELECT id,student_id,CASE WHEN writable_order+preserved_present<=
        CASE WHEN student_code='demo-profile-4' THEN LEAST(floor(total*0.90),GREATEST(ceil(total*0.70),
             round(total*target_attendance/100.0)))
             ELSE GREATEST(floor(total*0.75)+1,round(total*target_attendance/100.0)) END
        THEN 'PRESENT' ELSE 'ABSENT' END AS mark
    FROM distribution WHERE writable
)
INSERT INTO attendance_mark(session_id,student_id,mark,submitted_mark,created_by,updated_by)
SELECT id,student_id,mark,mark,'SYSTEM','SYSTEM' FROM marks
ON CONFLICT (session_id,student_id) DO UPDATE SET mark=excluded.mark,submitted_mark=excluded.submitted_mark,updated_by='SYSTEM'
WHERE attendance_mark.mark<>excluded.mark AND attendance_mark.revision=0 AND attendance_mark.updated_by='SYSTEM'
  AND attendance_mark.created_by='SYSTEM' AND NOT EXISTS (
      SELECT 1 FROM attendance_report r WHERE r.session_id=attendance_mark.session_id
        AND r.student_id=attendance_mark.student_id
  );

WITH staff AS (
    SELECT p.instructor_id,p.offering,(row_number() OVER (ORDER BY p.offering)-1)::int%4 AS sample
    FROM demo_named_papers p WHERE NOT p.issue_login
), days AS (
    SELECT DISTINCT class_on FROM demo_class_days
    WHERE class_on BETWEEN (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date-7
      AND (CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date+21
)
INSERT INTO staff_presence(id,account_id,campus_date,checked_in_at,available_until,checked_out_at,created_by,updated_by)
SELECT gen_random_uuid(),s.instructor_id,d.class_on,
       (d.class_on+CASE WHEN s.sample=0 THEN time '08:35' ELSE time '09:10' END) AT TIME ZONE 'Asia/Kolkata',
       CASE s.sample WHEN 0 THEN time '10:00' WHEN 2 THEN time '13:00' ELSE time '17:00' END,
       CASE WHEN s.sample IN (0,2) THEN
           (d.class_on+CASE s.sample WHEN 0 THEN time '09:55' ELSE time '13:05' END) AT TIME ZONE 'Asia/Kolkata'
       END,'SYSTEM','SYSTEM'
FROM staff s CROSS JOIN days d WHERE s.sample<>3 AND NOT EXISTS (
    SELECT 1 FROM staff_presence p WHERE p.account_id=s.instructor_id AND p.campus_date=d.class_on
);
