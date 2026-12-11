-- Optional eight-semester plan for the five fictional local students.
CREATE TEMP TABLE demo_degree_terms ON COMMIT DROP AS
SELECT s.account_id AS student_id,s.cohort_code,
       right(s.code,1)::int AS stage,sem.number AS semester,base.semester_number AS current_semester,
       CASE WHEN sem.number<base.semester_number THEN 'demo-h-'||right(s.code,1)||'-'||sem.number
            WHEN sem.number>base.semester_number THEN 'demo-p-'||right(s.code,1)||'-'||sem.number ELSE base.code END AS code,
       CASE WHEN sem.number<base.semester_number THEN base.starts_on-182*(base.semester_number-sem.number)
            WHEN sem.number>base.semester_number THEN base.ends_on+29+182*(sem.number-base.semester_number-1)
            ELSE base.starts_on END AS proposed_start
FROM student_profile s JOIN portal_account a ON a.id=s.account_id
JOIN academic_term base ON base.code='demo-term-'||right(s.code,1)
CROSS JOIN generate_series(1,8) AS sem(number)
WHERE s.created_by='SYSTEM' AND a.created_by='SYSTEM' AND base.created_by='SYSTEM'
  AND (a.login,s.code) IN (('demo.student.year1','demo-profile-1'),('demo.student.year2','demo-profile-2'),
    ('demo.student.year3','demo-profile-3'),('demo.student.year4','demo-profile-4'),('demo.student.incoming','demo-profile-5'));

DO $$
BEGIN
    IF (SELECT count(*) FROM demo_degree_terms)<>40 THEN
        RAISE EXCEPTION 'Expected the five local demo students with eight semesters each';
    END IF;
END $$;

INSERT INTO academic_term(code,name,starts_on,ends_on,semester_number,active,attendance_closed_at,
                          attendance_closed_by,created_by,updated_by)
SELECT code,'BTech CSE · Year '||((semester+1)/2),proposed_start,proposed_start+155,semester,
       semester>=current_semester,CASE WHEN semester<current_semester THEN CURRENT_TIMESTAMP END,
       CASE WHEN semester<current_semester THEN 'SYSTEM' END,'SYSTEM','SYSTEM'
FROM demo_degree_terms WHERE semester<>current_semester ON CONFLICT (code) DO NOTHING;

CREATE TEMP TABLE demo_degree_courses ON COMMIT DROP AS
SELECT sem,paper,title,CASE WHEN paper<=4 THEN 'THEORY' ELSE 'PRACTICAL' END AS kind,
       'deg-c-'||sem||'-'||paper AS code
FROM (VALUES
    (1,ARRAY['Engineering Mathematics I','Engineering Physics','Programming Fundamentals','Engineering Graphics','Physics Lab','Programming Lab','Workshop Practice','Communication Skills Lab']),
    (2,ARRAY['Engineering Mathematics II','Digital Logic','Object-Oriented Programming','Environmental Studies','Digital Logic Lab','Object-Oriented Programming Lab','Electronics Workshop','Design Studio']),
    (3,ARRAY['Data Structures','Discrete Mathematics','Computer Organization','Database Systems','Data Structures Lab','Database Systems Lab','Computer Organization Lab','Linux Tools Lab']),
    (4,ARRAY['Operating Systems','Algorithms','Probability and Statistics','Software Engineering','Operating Systems Lab','Algorithms Lab','Software Engineering Studio','Web Development Lab']),
    (5,ARRAY['Computer Networks','Machine Learning','Theory of Computation','Distributed Systems','Computer Networks Lab','Machine Learning Lab','Distributed Systems Lab','Applied Research Studio']),
    (6,ARRAY['Information Security','Compiler Design','Data Engineering','Human-Computer Interaction','Information Security Lab','Compiler Lab','Data Engineering Lab','Interaction Design Studio']),
    (7,ARRAY['Cloud Architecture','Engineering Management','Applied Artificial Intelligence','Professional Ethics','Cloud Architecture Lab','Applied AI Lab','Systems Design Studio','Research Methods Lab']),
    (8,ARRAY['Software Architecture','Technology Entrepreneurship','Responsible AI','Cloud Computing','Cloud Computing Lab','Systems Integration Lab','Applied Security Studio','Capstone Project'])
) AS curriculum(sem,titles)
CROSS JOIN LATERAL unnest(titles) WITH ORDINALITY AS papers(title,paper);

INSERT INTO college_course(code,name,department_code,course_kind,created_by,updated_by)
SELECT code,title,'cse',CASE WHEN sem=8 AND paper=8 THEN 'PROJECT' ELSE kind END,'SYSTEM','SYSTEM'
FROM demo_degree_courses ON CONFLICT (code) DO NOTHING;

CREATE TEMP TABLE demo_degree_new_papers ON COMMIT DROP AS
SELECT d.*,c.code AS course,c.title,'deg-o-'||d.stage||'-'||d.semester||'-'||c.paper AS offering,t.starts_on,t.ends_on
FROM demo_degree_terms d JOIN academic_term t ON t.code=d.code AND t.created_by='SYSTEM'
JOIN demo_degree_courses c ON c.sem=d.semester
WHERE NOT EXISTS (
    SELECT 1 FROM academic_enrollment e JOIN course_offering o ON o.code=e.offering_code
    WHERE e.student_id=d.student_id AND o.term_code=d.code
);

INSERT INTO course_offering(code,name,course_code,cohort_code,term_code,created_by,updated_by)
SELECT offering,title,course,cohort_code,code,'SYSTEM','SYSTEM'
FROM demo_degree_new_papers ON CONFLICT (code) DO NOTHING;

INSERT INTO academic_enrollment(offering_code,student_id,starts_on,ends_on,created_by,updated_by)
SELECT offering,student_id,starts_on,ends_on,'SYSTEM','SYSTEM'
FROM demo_degree_new_papers ON CONFLICT (offering_code,student_id) DO NOTHING;

CREATE TEMP TABLE demo_degree_papers ON COMMIT DROP AS
SELECT d.*,o.code AS offering,o.name,t.starts_on,t.ends_on,t.attendance_closed_at,a.id AS instructor_id,
       f.code AS faculty_code,c.course_kind,
       row_number() OVER (PARTITION BY d.code,COALESCE(c.course_kind IN ('PRACTICAL','PROJECT'),false) ORDER BY o.code)::int AS paper,
       count(*) OVER (PARTITION BY d.code,COALESCE(c.course_kind IN ('PRACTICAL','PROJECT'),false))::int AS paper_count
FROM demo_degree_terms d JOIN academic_term t ON t.code=d.code AND t.created_by='SYSTEM'
JOIN academic_enrollment e ON e.student_id=d.student_id AND e.created_by='SYSTEM' AND e.offering_code IS NOT NULL
JOIN course_offering o ON o.code=e.offering_code AND o.term_code=t.code AND o.created_by='SYSTEM'
JOIN college_course c ON c.code=o.course_code
JOIN portal_account a ON a.login='demo.schedule.'||(ARRAY['cse-1','cse-3','cse-5','cse-8','cse-incoming'])[d.stage]
    AND a.created_by='SYSTEM' AND a.role='FACULTY'
JOIN faculty_profile f ON f.account_id=a.id AND f.created_by='SYSTEM'
WHERE (d.semester<>d.current_semester OR d.stage IN (1,2,5))
  AND NOT EXISTS (SELECT 1 FROM academic_enrollment other WHERE other.offering_code=o.code AND other.student_id<>d.student_id);

INSERT INTO faculty_assignment(code,name,faculty_code,offering_code,active,created_by,updated_by)
SELECT 'deg-'||left(md5(offering),16),name,faculty_code,offering,semester>=current_semester,'SYSTEM','SYSTEM'
FROM demo_degree_papers ON CONFLICT (faculty_code,offering_code) DO NOTHING;

UPDATE academic_enrollment e SET starts_on=p.starts_on,updated_by='SYSTEM'
FROM demo_degree_papers p WHERE e.offering_code=p.offering AND e.student_id=p.student_id
  AND e.created_by='SYSTEM' AND e.updated_by='SYSTEM' AND e.revision=0 AND e.starts_on>p.starts_on;

CREATE TEMP TABLE demo_degree_windows ON COMMIT DROP AS
WITH terms AS (
    SELECT d.code,d.stage,d.semester=d.current_semester AS is_current,t.starts_on,LEAST(t.ends_on,COALESCE(
        lead(t.starts_on) OVER (PARTITION BY d.student_id ORDER BY d.semester)-1,t.ends_on)) AS last_day
    FROM demo_degree_terms d JOIN academic_term t ON t.code=d.code
), finals AS (
    SELECT terms.*,LEAST(date_trunc('week',last_day-17)::date,(
        SELECT min((x.starts_at AT TIME ZONE 'Asia/Kolkata')::date)
        FROM college_exam x JOIN course_offering o ON o.code=x.offering_code
        WHERE terms.is_current AND terms.stage IN (1,2) AND o.term_code=terms.code
          AND x.assessment='END_SEM' AND x.state IN ('SCHEDULED','RELEASED')
    )) AS finals FROM terms
), midterms AS (
    SELECT finals.*,date_trunc('week',LEAST(starts_on+112,finals-14))::date AS second_midterm FROM finals
)
SELECT code,starts_on+CASE WHEN is_current AND stage IN (1,2) THEN 21 ELSE 0 END AS first_class,
       date_trunc('week',starts_on+LEAST(56,(second_midterm-starts_on)/2))::date AS first_midterm,
       second_midterm,finals FROM midterms;

-- Keep published exams and grades. Add the missing regular exam periods for the fictional offerings.
WITH ranges AS (
    SELECT p.*,x.assessment,x.label,x.start_day,x.duration
    FROM demo_degree_papers p JOIN demo_degree_windows w ON w.code=p.code
    CROSS JOIN LATERAL (VALUES
        ('MIDTERM_1','Midterm 1',w.first_midterm,90),('MIDTERM_2','Midterm 2',w.second_midterm,90),
        ('END_SEM','End-sem examination',w.finals,120),('END_SEM_PRACTICAL','End-sem practicals',w.finals+7,100)
    ) x(assessment,label,start_day,duration)
    WHERE (COALESCE(p.course_kind,'THEORY')='THEORY' AND x.assessment<>'END_SEM_PRACTICAL')
       OR (p.course_kind IN ('PRACTICAL','PROJECT') AND x.assessment='END_SEM_PRACTICAL')
), papers AS (
    SELECT r.*,((r.start_day+(r.paper-1)/2)+make_time(9+4*mod(r.paper-1,2),0,0))
        AT TIME ZONE 'Asia/Kolkata' AS start_at
    FROM ranges r
    WHERE NOT EXISTS (
        SELECT 1 FROM college_exam x WHERE x.offering_code=r.offering AND x.assessment=r.assessment
          AND x.kind='REGULAR' AND x.state<>'CANCELLED'
    )
), inserted AS (
    INSERT INTO college_exam(id,offering_code,title,kind,room,starts_at,ends_at,max_score,pass_score,state,released_at,
                             assessment,created_by,updated_by)
    SELECT gen_random_uuid(),p.offering,p.name||' · '||p.label,'REGULAR','CSE Exam Hall '||p.stage,p.start_at,
           p.start_at+make_interval(mins=>p.duration),100,40,
           CASE WHEN p.start_at+interval '3 hours'<CURRENT_TIMESTAMP THEN 'RELEASED' ELSE 'SCHEDULED' END,
           CASE WHEN p.start_at+interval '3 hours'<CURRENT_TIMESTAMP THEN p.start_at+interval '3 hours' END,
           p.assessment,'SYSTEM','SYSTEM'
    FROM papers p
    WHERE NOT EXISTS (
        SELECT 1 FROM college_exam x JOIN course_offering o ON o.code=x.offering_code
        WHERE o.cohort_code=p.cohort_code AND x.state IN ('SCHEDULED','RELEASED')
          AND x.starts_at<p.start_at+make_interval(mins=>p.duration) AND x.ends_at>p.start_at
    )
    RETURNING id,offering_code,state,assessment
)
INSERT INTO exam_result(exam_id,student_id,score,created_by,updated_by)
SELECT x.id,p.student_id,68+mod(p.paper*7+p.semester,25),'SYSTEM','SYSTEM'
FROM inserted x JOIN demo_degree_papers p ON p.offering=x.offering_code WHERE x.state='RELEASED';

CREATE TEMP TABLE demo_degree_lessons ON COMMIT DROP AS
WITH times AS (
    SELECT p.*,d.day::date AS teaching_day,t.begins,t.ends
    FROM demo_degree_papers p JOIN demo_degree_windows w ON w.code=p.code
    CROSS JOIN LATERAL generate_series(w.first_class,w.finals-5,interval '1 day') d(day)
    CROSS JOIN (VALUES (1,time '09:00',time '09:50'),(2,time '10:00',time '10:50'),
                       (3,time '11:00',time '11:50'),(4,time '12:00',time '13:50')) t(slot,begins,ends)
    WHERE extract(isodow FROM d.day) BETWEEN 1 AND 5
      AND COALESCE(p.course_kind IN ('PRACTICAL','PROJECT'),false)=(t.slot=4)
      AND p.paper=1+mod((extract(isodow FROM d.day)::int-1)*CASE WHEN t.slot=4 THEN 1 ELSE 3 END
                        +CASE WHEN t.slot=4 THEN 0 ELSE t.slot-1 END,p.paper_count)
      AND d.day::date NOT BETWEEN w.first_midterm AND w.first_midterm+4
      AND d.day::date NOT BETWEEN w.second_midterm AND w.second_midterm+4
      AND NOT EXISTS (SELECT 1 FROM campus_festival_holiday h WHERE h.holiday_on=d.day::date)
      AND NOT EXISTS (
          SELECT 1 FROM college_exam x JOIN course_offering o ON o.code=x.offering_code
          WHERE o.term_code=p.code AND x.state IN ('SCHEDULED','RELEASED')
            AND (x.starts_at AT TIME ZONE 'Asia/Kolkata')::date=d.day::date
      )
)
SELECT gen_random_uuid() AS id,t.offering,t.code AS term_code,t.teaching_day,t.cohort_code,t.instructor_id,
       (t.teaching_day+t.begins) AT TIME ZONE 'Asia/Kolkata' AS starts_at,
       (t.teaching_day+t.ends) AT TIME ZONE 'Asia/Kolkata' AS ends_at,'CSE Classroom '||t.stage AS room
FROM times t;

WITH teaching_days AS (SELECT DISTINCT term_code,teaching_day FROM demo_degree_lessons)
UPDATE academic_session s SET state='CANCELLED',updated_by='SYSTEM'
FROM demo_degree_papers p
WHERE s.offering_code=p.offering AND p.stage IN (1,2) AND p.semester=p.current_semester
  AND s.state<>'CANCELLED' AND s.created_by='SYSTEM' AND s.updated_by='SYSTEM' AND s.revision=0
  AND NOT EXISTS (SELECT 1 FROM teaching_days d WHERE d.term_code=p.code
                    AND d.teaching_day=(s.starts_at AT TIME ZONE 'Asia/Kolkata')::date)
  AND NOT EXISTS (SELECT 1 FROM attendance_report r WHERE r.session_id=s.id)
  AND NOT EXISTS (SELECT 1 FROM attendance_mark m WHERE m.session_id=s.id
                    AND (m.revision>0 OR m.created_by<>'SYSTEM' OR m.updated_by<>'SYSTEM'));

CREATE TEMP TABLE demo_degree_occupied ON COMMIT DROP AS
SELECT cohort_code,instructor_id,lower(room) AS room,tstzrange(starts_at,ends_at,'[)') AS class_time
FROM academic_session WHERE state<>'CANCELLED';
CREATE INDEX ON demo_degree_occupied USING gist (class_time);
ANALYZE demo_degree_occupied;

INSERT INTO academic_session(id,offering_code,instructor_id,cohort_code,room,starts_at,ends_at,state,created_by,updated_by)
SELECT d.id,d.offering,d.instructor_id,d.cohort_code,d.room,d.starts_at,d.ends_at,
       CASE WHEN d.ends_at<=CURRENT_TIMESTAMP THEN 'SUBMITTED' ELSE 'SCHEDULED' END,'SYSTEM','SYSTEM'
FROM demo_degree_lessons d WHERE NOT EXISTS (
    SELECT 1 FROM demo_degree_occupied s WHERE s.class_time && tstzrange(d.starts_at,d.ends_at,'[)')
      AND (s.cohort_code=d.cohort_code OR s.instructor_id=d.instructor_id OR s.room=lower(d.room))
);

UPDATE academic_session s SET state='SUBMITTED',updated_by='SYSTEM'
FROM demo_degree_papers p WHERE s.offering_code=p.offering AND s.state='SCHEDULED'
  AND s.created_by='SYSTEM' AND s.updated_by='SYSTEM' AND s.revision=0 AND s.ends_at<=CURRENT_TIMESTAMP;

CREATE TEMP TABLE demo_degree_marks ON COMMIT DROP AS
SELECT s.id,p.student_id,p.attendance_closed_at,
       CASE WHEN mod(row_number() OVER (PARTITION BY p.offering ORDER BY s.starts_at,s.id),7)=0
            THEN 'ABSENT' ELSE 'PRESENT' END AS mark
FROM demo_degree_papers p JOIN academic_session s ON s.offering_code=p.offering
WHERE s.state='SUBMITTED' AND s.created_by='SYSTEM' AND s.ends_at<=CURRENT_TIMESTAMP
  AND (s.starts_at AT TIME ZONE 'Asia/Kolkata')::date BETWEEN p.starts_on AND p.ends_on
  AND NOT EXISTS (SELECT 1 FROM attendance_records m WHERE m.session_id=s.id AND m.student_id=p.student_id);

INSERT INTO attendance_mark(session_id,student_id,mark,submitted_mark,created_by,updated_by)
SELECT id,student_id,mark,mark,'SYSTEM','SYSTEM' FROM demo_degree_marks WHERE attendance_closed_at IS NULL
ON CONFLICT (session_id,student_id) DO NOTHING;

INSERT INTO attendance_mark_archive(session_id,student_id,mark,submitted_mark,created_by,updated_by)
SELECT id,student_id,mark,mark,'SYSTEM','SYSTEM' FROM demo_degree_marks WHERE attendance_closed_at IS NOT NULL
ON CONFLICT (session_id,student_id) DO NOTHING;

-- Populate the AI and Data Science semester-six example used in the timetable filters.
WITH ai_papers AS (
    SELECT o.code,o.name,t.starts_on,t.ends_on,c.course_kind,right(o.code,1)::int AS paper
    FROM course_offering o JOIN academic_term t ON t.code=o.term_code
    JOIN college_course c ON c.code=o.course_code
    WHERE o.code ~ '^tt-c-aids-6-[1-4]$' AND o.term_code='tt-term-6' AND o.created_by='SYSTEM'
), ai_exams AS (
    SELECT p.*,e.assessment,e.label,
           ((date_trunc('week',p.starts_on+e.weeks*7)::date+(p.paper-1)/2)
             +make_time(9+4*mod(p.paper-1,2),0,0)) AT TIME ZONE 'Asia/Kolkata' AS begins
    FROM ai_papers p CROSS JOIN (VALUES
        ('MIDTERM_1','Midterm 1',4),('MIDTERM_2','Midterm 2',8),
        ('END_SEM','End-sem examination',12),('END_SEM_PRACTICAL','End-sem practicals',13)
    ) e(assessment,label,weeks)
    WHERE (p.course_kind='PRACTICAL')=(e.assessment='END_SEM_PRACTICAL')
)
INSERT INTO college_exam(id,offering_code,title,kind,room,starts_at,ends_at,max_score,pass_score,state,
                         assessment,created_by,updated_by)
SELECT gen_random_uuid(),p.code,p.name||' · '||p.label,'REGULAR','AI & Data Science Exam Hall',
       p.begins,p.begins+interval '90 minutes',100,40,'SCHEDULED',p.assessment,'SYSTEM','SYSTEM'
FROM ai_exams p WHERE (p.begins AT TIME ZONE 'Asia/Kolkata')::date<=p.ends_on AND NOT EXISTS (
    SELECT 1 FROM college_exam x WHERE x.offering_code=p.code AND x.assessment=p.assessment AND x.state<>'CANCELLED'
);
