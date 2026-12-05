-- Run on the local demo database after V11 and the five demo students are available.
SELECT id FROM identity_lock WHERE id=1 FOR UPDATE;

CREATE TEMP TABLE demo_teaching_clock ON COMMIT DROP AS
SELECT date_trunc('week',CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date AS week;

CREATE TEMP TABLE demo_teaching_students ON COMMIT DROP AS
SELECT s.account_id,s.cohort_code,'demo-term-'||right(s.code,1) AS term,
       right(s.code,1)::int AS stage
FROM student_profile s JOIN portal_account a ON a.id=s.account_id
WHERE s.code IN ('demo-profile-1','demo-profile-2','demo-profile-3','demo-profile-4','demo-profile-5')
  AND a.login IN ('demo.student.year1','demo.student.year2','demo.student.year3','demo.student.year4','demo.student.incoming');

DO $$
BEGIN
    IF (SELECT count(*) FROM demo_teaching_students)<>5
        OR NOT EXISTS (SELECT 1 FROM portal_account WHERE login='demo.instructor') THEN
        RAISE EXCEPTION 'This seed requires the five existing local demo students and their instructor';
    END IF;
END;
$$;

INSERT INTO college_program (code,name,department_code,created_by,updated_by)
SELECT 'tt-p-'||code,left('Demo BTech · '||name,140),code,'SYSTEM','SYSTEM'
FROM academic_department ON CONFLICT (code) DO NOTHING;

INSERT INTO academic_term (code,name,starts_on,ends_on,semester_number,created_by,updated_by)
SELECT 'tt-term-'||semester,'Demo teaching term · Semester '||semester,week-28,week+76,semester,'SYSTEM','SYSTEM'
FROM generate_series(1,8) semester CROSS JOIN demo_teaching_clock ON CONFLICT (code) DO NOTHING;

CREATE TEMP TABLE demo_teaching_groups ON COMMIT DROP AS
SELECT d.code AS department,d.name AS department_name,sem AS semester,tag.key||'-'||sem AS key,
       COALESCE(s.cohort_code,'tt-g-'||tag.key||'-'||sem) AS cohort,
       COALESCE(s.term,'tt-term-'||sem) AS term,s.account_id
FROM academic_department d CROSS JOIN generate_series(1,8) sem
CROSS JOIN LATERAL (SELECT CASE WHEN length(d.code)<=10 THEN d.code ELSE left(d.code,5)||left(md5(d.code),5) END AS key) tag
LEFT JOIN (SELECT ds.*,t.semester_number FROM demo_teaching_students ds JOIN academic_term t ON t.code=ds.term
    WHERE ds.stage<>5) s ON d.code='cse' AND s.semester_number=sem
UNION ALL
SELECT 'cse',d.name,1,'cse-incoming',s.cohort_code,s.term,s.account_id
FROM demo_teaching_students s JOIN academic_department d ON d.code='cse' WHERE s.stage=5;

INSERT INTO college_cohort (code,name,program_code,created_by,updated_by)
SELECT cohort,left(department_name||' · Semester '||semester,140),'tt-p-'||department,'SYSTEM','SYSTEM'
FROM demo_teaching_groups WHERE account_id IS NULL ON CONFLICT (code) DO NOTHING;

-- The fixture instructor's random password was discarded when the demo was created.
-- These teaching profiles supply realistic assignment scopes and have no distributed credentials.
INSERT INTO portal_account (id,login,display_name,password_hash,role,password_change_required,created_by,updated_by)
SELECT gen_random_uuid(),'demo.schedule.'||g.key,'Demo faculty · '||upper(g.key),a.password_hash,
    'FACULTY',true,'SYSTEM','SYSTEM'
FROM demo_teaching_groups g CROSS JOIN portal_account a WHERE a.login='demo.instructor'
ON CONFLICT (login) DO NOTHING;

INSERT INTO faculty_profile (code,name,account_id,department_code,created_by,updated_by)
SELECT 'tt-f-'||g.key,a.display_name,a.id,g.department,'SYSTEM','SYSTEM'
FROM demo_teaching_groups g JOIN portal_account a ON a.login='demo.schedule.'||g.key
ON CONFLICT (code) DO NOTHING;

CREATE TEMP TABLE demo_teaching_new_courses ON COMMIT DROP AS
SELECT g.*,part.nr,'tt-c-'||g.key||'-'||part.nr AS code,
    left(g.department_name,88)||' · '||part.title AS title,part.kind
FROM demo_teaching_groups g CROSS JOIN (VALUES
    (1,'Core methods','THEORY'),(2,'Systems and design','THEORY'),
    (3,'Applied analysis','THEORY'),(4,'Design laboratory','PRACTICAL')
) part(nr,title,kind)
WHERE g.account_id IS NULL OR g.key IN ('cse-1','cse-3','cse-5','cse-incoming');

INSERT INTO college_course (code,name,department_code,course_kind,created_by,updated_by)
SELECT code,title,department,kind,'SYSTEM','SYSTEM' FROM demo_teaching_new_courses ON CONFLICT (code) DO NOTHING;

INSERT INTO course_offering (code,name,course_code,cohort_code,term_code,created_by,updated_by)
SELECT code,title,code,cohort,term,'SYSTEM','SYSTEM' FROM demo_teaching_new_courses ON CONFLICT (code) DO NOTHING;

INSERT INTO academic_enrollment (offering_code,student_id,starts_on,ends_on,created_by,updated_by)
SELECT c.code,c.account_id,t.starts_on,t.ends_on,'SYSTEM','SYSTEM'
FROM demo_teaching_new_courses c JOIN academic_term t ON t.code=c.term WHERE c.account_id IS NOT NULL
ON CONFLICT (offering_code,student_id) DO NOTHING;

CREATE TEMP TABLE demo_teaching_offerings ON COMMIT DROP AS
SELECT g.key,g.term,g.cohort,o.code,o.name,a.id AS instructor,g.account_id,
    COALESCE(c.course_kind,'THEORY') IN ('PRACTICAL','PROJECT') AS practical
FROM demo_teaching_groups g JOIN course_offering o ON o.cohort_code=g.cohort AND o.term_code=g.term
JOIN college_course c ON c.code=o.course_code JOIN portal_account a ON a.login='demo.schedule.'||g.key
WHERE o.active AND o.created_by='SYSTEM'
  AND (g.account_id IS NULL OR EXISTS (SELECT 1 FROM academic_enrollment e
      WHERE e.student_id=g.account_id AND e.offering_code=o.code));

INSERT INTO faculty_assignment (code,name,faculty_code,offering_code,created_by,updated_by)
SELECT 'tt-a-'||left(md5(o.code),14),o.name,'tt-f-'||o.key,o.code,'SYSTEM','SYSTEM'
FROM demo_teaching_offerings o ON CONFLICT (faculty_code,offering_code) DO NOTHING;

WITH courses AS (
    SELECT *,row_number() OVER (PARTITION BY key,practical ORDER BY code) AS rank,
        count(*) OVER (PARTITION BY key,practical) AS total
    FROM demo_teaching_offerings
), slots AS (
    SELECT c.*,days.day,block.starts,block.ends,
        'Demo '||upper(c.key)||CASE WHEN c.practical THEN ' · Lab' ELSE ' · Classroom' END AS room
    FROM courses c CROSS JOIN generate_series(1,5) days(day)
    CROSS JOIN (VALUES (1,'09:00'::time,'09:50'::time),(2,'10:00'::time,'10:50'::time),
      (3,'11:00'::time,'11:50'::time),(4,'12:00'::time,'13:50'::time)) block(nr,starts,ends)
    WHERE c.practical=(block.nr=4)
      AND c.rank=MOD(CASE WHEN c.practical THEN days.day-1 ELSE 3*(days.day-1)+block.nr-1 END,c.total)+1
)
INSERT INTO weekly_timetable_slot (id,offering_code,instructor_id,weekday,start_time,end_time,room,active,created_by,updated_by)
SELECT gen_random_uuid(),s.code,s.instructor,s.day,s.starts,s.ends,s.room,true,'SYSTEM','SYSTEM'
FROM slots s WHERE NOT EXISTS (SELECT 1 FROM weekly_timetable_slot existing
    WHERE existing.instructor_id=s.instructor AND existing.weekday=s.day AND existing.start_time=s.starts);

CREATE TEMP TABLE demo_teaching_dates ON COMMIT DROP AS
SELECT gen_random_uuid() AS id,w.id AS slot,w.offering_code,w.instructor_id,w.room,o.cohort,o.account_id,
    (day.at::date+w.start_time) AT TIME ZONE 'Asia/Kolkata' AS starts_at,
    (day.at::date+w.end_time) AT TIME ZONE 'Asia/Kolkata' AS ends_at
FROM weekly_timetable_slot w JOIN demo_teaching_offerings o ON o.code=w.offering_code AND o.instructor=w.instructor_id
JOIN academic_term t ON t.code=o.term CROSS JOIN demo_teaching_clock clk
CROSS JOIN LATERAL generate_series(GREATEST(t.starts_on,clk.week-56),t.ends_on,INTERVAL '1 day') day(at)
WHERE w.active AND EXTRACT(ISODOW FROM day.at)=w.weekday
  AND NOT EXISTS (SELECT 1 FROM campus_festival_holiday h WHERE h.holiday_on=day.at::date);

INSERT INTO academic_session (id,offering_code,instructor_id,cohort_code,room,starts_at,ends_at,state,weekly_slot_id,created_by,updated_by)
SELECT d.id,d.offering_code,d.instructor_id,d.cohort,d.room,d.starts_at,d.ends_at,
    CASE WHEN d.account_id IS NOT NULL AND d.ends_at<CURRENT_TIMESTAMP THEN 'SUBMITTED' ELSE 'SCHEDULED' END,
    d.slot,'SYSTEM','SYSTEM' FROM demo_teaching_dates d
WHERE NOT EXISTS (SELECT 1 FROM academic_session s WHERE s.starts_at<d.ends_at AND s.ends_at>d.starts_at
    AND s.state<>'CANCELLED' AND (s.cohort_code=d.cohort OR s.instructor_id=d.instructor_id OR lower(s.room)=lower(d.room)))
AND NOT EXISTS (SELECT 1 FROM college_exam x JOIN course_offering o ON o.code=x.offering_code
    WHERE o.cohort_code=d.cohort AND x.state IN ('SCHEDULED','RELEASED') AND x.starts_at<d.ends_at AND x.ends_at>d.starts_at)
ON CONFLICT (weekly_slot_id,starts_at) DO NOTHING;

INSERT INTO attendance_mark (session_id,student_id,mark,submitted_mark,created_by,updated_by)
SELECT s.id,d.account_id,m.mark,m.mark,'SYSTEM','SYSTEM'
FROM demo_teaching_dates d JOIN academic_session s ON s.id=d.id
CROSS JOIN LATERAL (SELECT CASE WHEN mod(EXTRACT(DOY FROM d.starts_at)::int,7)=0
    THEN 'ABSENT' ELSE 'PRESENT' END AS mark) m
WHERE s.state='SUBMITTED' AND d.account_id IS NOT NULL;

-- Finished semesters for the demo accounts use the same history read path as real archives.
CREATE TEMP TABLE demo_finished_courses ON COMMIT DROP AS
SELECT t.code AS term,t.starts_on,o.code,o.name,o.cohort_code,e.student_id,
    row_number() OVER (PARTITION BY t.code ORDER BY o.code) AS position
FROM demo_teaching_students ds JOIN academic_enrollment e ON e.student_id=ds.account_id
JOIN course_offering o ON o.code=e.offering_code JOIN academic_term t ON t.code=o.term_code
WHERE t.code LIKE 'demo-h-%' AND t.attendance_closed_at IS NULL
 AND t.ends_on<(CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Kolkata')::date;

INSERT INTO faculty_assignment (code,name,faculty_code,offering_code,active,created_by,updated_by)
SELECT 'tt-a-'||left(md5(code),14),name,'demo-instructor',code,false,'SYSTEM','SYSTEM'
FROM demo_finished_courses ON CONFLICT (faculty_code,offering_code) DO NOTHING;

CREATE TEMP TABLE demo_finished_sessions ON COMMIT DROP AS
SELECT gen_random_uuid() AS id,c.*,a.id AS instructor,
    ((c.starts_on+i*7+(c.position::int-1)/4)::timestamp+
        make_interval(hours=>9+(c.position::int-1)%4)) AT TIME ZONE 'Asia/Kolkata' AS starts_at,
    CASE WHEN mod(i+c.position,7)=0 THEN 'ABSENT' ELSE 'PRESENT' END AS mark
FROM demo_finished_courses c CROSS JOIN generate_series(2,9) i
JOIN portal_account a ON a.login='demo.instructor';

INSERT INTO academic_session (id,offering_code,instructor_id,cohort_code,room,starts_at,ends_at,state,created_by,updated_by)
SELECT id,code,instructor,cohort_code,'Demo archived class',starts_at,starts_at+INTERVAL '50 minutes',
    'SUBMITTED','SYSTEM','SYSTEM' FROM demo_finished_sessions;

INSERT INTO attendance_mark_archive (session_id,student_id,mark,submitted_mark,created_by,updated_by)
SELECT id,student_id,mark,mark,'SYSTEM','SYSTEM' FROM demo_finished_sessions;

UPDATE academic_term SET attendance_closed_at=CURRENT_TIMESTAMP,attendance_closed_by='SYSTEM',updated_by='SYSTEM'
WHERE code IN (SELECT term FROM demo_finished_courses);

UPDATE college_exam x SET assessment='END_SEM_PRACTICAL',updated_by='SYSTEM'
FROM course_offering o JOIN college_course c ON c.code=o.course_code
WHERE x.offering_code=o.code AND o.code LIKE 'demo-%' AND c.course_kind='PRACTICAL'
  AND x.assessment IN ('OTHER','END_SEM') AND x.kind='REGULAR' AND x.created_by='SYSTEM';

CREATE TEMP TABLE demo_student_exams ON COMMIT DROP AS
WITH ranked AS (
SELECT ds.stage,e.student_id,o.code,o.name,c.course_kind,t.starts_on,t.ends_on,
       (row_number() OVER (PARTITION BY e.student_id,t.code ORDER BY o.code)-1)::int AS ordinal
FROM demo_teaching_students ds JOIN academic_enrollment e ON e.student_id=ds.account_id
JOIN course_offering o ON o.code=e.offering_code
JOIN college_course c ON c.code=o.course_code JOIN academic_term t ON t.code=o.term_code
WHERE ds.stage<>5 AND o.code LIKE ANY(ARRAY['demo-%','tt-c-cse-%'])
)
SELECT gen_random_uuid() AS id,o.student_id,o.code,o.name,plan.assessment,
    ((o.starts_on+plan.offset_days+o.ordinal/3)::timestamp + make_interval(hours=>8+2*mod(o.ordinal,3)))
            AT TIME ZONE 'Asia/Kolkata' AS starts_at,
    CASE WHEN o.stage=4 AND o.code='demo-live-4-1' AND plan.assessment='MIDTERM_2' THEN NULL
         ELSE 65+mod(o.ordinal*9+plan.offset_days,27) END AS score
FROM ranked o
CROSS JOIN LATERAL (VALUES
    ('MIDTERM_1',21),('MIDTERM_2',42),('END_SEM',o.ends_on-o.starts_on-14),
    ('END_SEM_PRACTICAL',o.ends_on-o.starts_on-7)
) plan(assessment,offset_days)
WHERE ((plan.assessment='END_SEM_PRACTICAL' AND o.course_kind='PRACTICAL')
       OR (plan.assessment<>'END_SEM_PRACTICAL' AND COALESCE(o.course_kind,'THEORY') IN ('THEORY','HONOURS','MINOR')))
  AND NOT EXISTS (SELECT 1 FROM college_exam x WHERE x.offering_code=o.code AND x.assessment=plan.assessment
      AND x.kind='REGULAR' AND x.state<>'CANCELLED');

INSERT INTO college_exam (id,offering_code,title,kind,room,starts_at,ends_at,max_score,pass_score,state,released_at,
    assessment,created_by,updated_by)
SELECT id,code,name||' · '||replace(assessment,'_',' '),'REGULAR','Demo Examination Centre',starts_at,
    starts_at+INTERVAL '45 minutes',100,40,
    CASE WHEN starts_at+INTERVAL '45 minutes'<CURRENT_TIMESTAMP THEN 'RELEASED'
         WHEN starts_at<CURRENT_TIMESTAMP+INTERVAL '31 days' THEN 'SCHEDULED' ELSE 'DRAFT' END,
    CASE WHEN starts_at+INTERVAL '45 minutes'<CURRENT_TIMESTAMP THEN starts_at+INTERVAL '45 minutes' END,
    assessment,'SYSTEM','SYSTEM' FROM demo_student_exams;

INSERT INTO exam_result (exam_id,student_id,score,created_by,updated_by)
SELECT x.id,d.student_id,d.score,'SYSTEM','SYSTEM'
FROM demo_student_exams d JOIN college_exam x ON x.id=d.id WHERE x.state='RELEASED';

WITH original AS (
    SELECT x.id,x.offering_code,x.starts_at,x.title,r.student_id
    FROM college_exam x JOIN exam_result r ON r.exam_id=x.id
    JOIN demo_teaching_students s ON s.account_id=r.student_id AND s.stage=4
    WHERE x.offering_code='demo-live-4-1' AND x.assessment='MIDTERM_2' AND r.score IS NULL
      AND NOT EXISTS (SELECT 1 FROM college_exam replacement WHERE replacement.makeup_exam_for=x.id)
), makeup AS (
    INSERT INTO college_exam (id,offering_code,title,kind,room,starts_at,ends_at,max_score,pass_score,
        state,released_at,assessment,makeup_exam_for,created_by,updated_by)
    SELECT gen_random_uuid(),offering_code,'Software Architecture · Re-midterm','REGULAR','Demo Exam Hall 4',
        starts_at+INTERVAL '10 days',starts_at+INTERVAL '10 days 45 minutes',100,40,
        CASE WHEN starts_at+INTERVAL '10 days 45 minutes'<CURRENT_TIMESTAMP THEN 'RELEASED' ELSE 'SCHEDULED' END,
        CASE WHEN starts_at+INTERVAL '10 days 45 minutes'<CURRENT_TIMESTAMP THEN starts_at+INTERVAL '10 days 45 minutes' END,
        'RE_MIDTERM',id,'SYSTEM','SYSTEM' FROM original RETURNING id,makeup_exam_for,state
)
INSERT INTO exam_result (exam_id,student_id,score,created_by,updated_by)
SELECT m.id,original.student_id,82,'SYSTEM','SYSTEM'
FROM makeup m JOIN original ON original.id=m.makeup_exam_for WHERE m.state='RELEASED';
