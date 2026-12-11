-- Optional local demo refresh, after teaching-demo.sql. Run in one transaction.
-- Restrict all edits to institutional demo offerings and SYSTEM-created records.
CREATE TEMP TABLE demo_assessment_terms ON COMMIT DROP AS
SELECT t.code,
       CASE WHEN t.code LIKE 'demo-term-%' THEN DATE '2026-09-14' ELSE t.starts_on+56 END AS first_midterm,
       CASE WHEN t.code LIKE 'demo-term-%' THEN DATE '2026-11-09' ELSE t.starts_on+112 END AS second_midterm,
       CASE WHEN t.code LIKE 'demo-term-%' THEN DATE '2026-12-21' ELSE t.ends_on-18 END AS finals
FROM academic_term t
WHERE t.code ~ '^demo-(term-[1-4]|h-[2-4]-[1-7])$' AND EXISTS (
    SELECT 1 FROM course_offering o JOIN college_exam x ON x.offering_code=o.code
    WHERE o.term_code=t.code AND o.code LIKE 'demo-%' AND x.created_by='SYSTEM'
);

-- The live fixtures model a July–December teaching term, with January reserved for follow-up.
UPDATE academic_term t SET starts_on=DATE '2026-07-20',updated_by='SYSTEM'
FROM demo_assessment_terms d WHERE t.code=d.code AND t.code LIKE 'demo-term-%'
  AND t.starts_on>DATE '2026-07-20' AND t.created_by='SYSTEM';

UPDATE academic_enrollment e SET starts_on=t.starts_on,updated_by='SYSTEM'
FROM course_offering o JOIN academic_term t ON t.code=o.term_code JOIN demo_assessment_terms d ON d.code=t.code,
     portal_account a
WHERE e.offering_code=o.code AND e.student_id=a.id AND a.login LIKE 'demo.student.%'
  AND o.code LIKE 'demo-%' AND t.code LIKE 'demo-term-%' AND e.created_by='SYSTEM' AND e.starts_on>t.starts_on;

CREATE TEMP TABLE demo_assessment_papers ON COMMIT DROP AS
SELECT o.code,o.name,o.term_code,COALESCE(c.course_kind,'THEORY') AS course_kind,d.first_midterm,d.second_midterm,d.finals,
       (row_number() OVER (PARTITION BY o.term_code,COALESCE(c.course_kind,'THEORY') ORDER BY o.code)-1)::int AS paper_order
FROM course_offering o JOIN college_course c ON c.code=o.course_code
JOIN demo_assessment_terms d ON d.code=o.term_code
WHERE o.code LIKE 'demo-%' AND o.created_by='SYSTEM' AND EXISTS (
    SELECT 1 FROM academic_enrollment e JOIN portal_account a ON a.id=e.student_id
    WHERE e.offering_code=o.code AND a.login LIKE 'demo.student.%'
);

WITH slots AS (
    SELECT x.id,p.name,
        CASE WHEN p.course_kind IN ('HONOURS','MINOR','PROJECT')
                  OR (p.course_kind='PRACTICAL' AND p.term_code LIKE 'demo-term-%'
                      AND x.state='RELEASED' AND x.starts_at::date<p.finals)
             THEN 'OTHER' ELSE x.assessment END AS assessment,
        CASE
            WHEN p.course_kind IN ('HONOURS','MINOR') THEN CASE
                WHEN x.assessment='MIDTERM_1' OR x.title LIKE '% · Review 1' THEN p.first_midterm+3
                WHEN x.assessment='MIDTERM_2' OR x.title LIKE '% · Review 2' THEN p.second_midterm+3
                WHEN x.assessment='END_SEM' OR x.title LIKE '% · Final assessment' THEN p.finals+10
            END
            WHEN p.course_kind='PROJECT' AND x.state<>'RELEASED' THEN p.finals+9
            WHEN p.course_kind='PROJECT' THEN NULL
            WHEN p.course_kind='PRACTICAL' AND p.term_code LIKE 'demo-term-%'
                AND x.state='RELEASED' AND x.starts_at::date<p.finals THEN NULL
            WHEN x.assessment='MIDTERM_1' THEN p.first_midterm
            WHEN x.assessment='MIDTERM_2' THEN p.second_midterm
            WHEN x.assessment='RE_MIDTERM' THEN p.second_midterm+9
            WHEN x.assessment='END_SEM' THEN p.finals
            WHEN x.assessment='END_SEM_PRACTICAL' THEN p.finals+7
        END + p.paper_order/2 AS exam_date,
        9+4*mod(p.paper_order,2) AS exam_hour,
        CASE
            WHEN p.course_kind IN ('HONOURS','MINOR') THEN p.name||' · '||CASE x.assessment
                WHEN 'MIDTERM_1' THEN 'Review 1' WHEN 'MIDTERM_2' THEN 'Review 2'
                WHEN 'END_SEM' THEN 'Final assessment' ELSE COALESCE(substring(x.title from ' · (.*)$'),x.title) END
            WHEN p.course_kind='PRACTICAL' AND p.term_code LIKE 'demo-term-%'
                AND x.state='RELEASED' AND x.starts_at::date<p.finals THEN p.name||' · Coursework review'
        END AS revised_title
    FROM college_exam x JOIN demo_assessment_papers p ON p.code=x.offering_code
    WHERE x.created_by='SYSTEM' AND x.kind='REGULAR' AND x.state<>'CANCELLED'
), dates AS (
    SELECT *, (exam_date::timestamp+make_interval(hours=>exam_hour)) AT TIME ZONE 'Asia/Kolkata' AS exam_start
    FROM slots
)
UPDATE college_exam x SET assessment=d.assessment,title=COALESCE(d.revised_title,x.title),
    starts_at=COALESCE(d.exam_start,x.starts_at),
    ends_at=COALESCE(d.exam_start+(x.ends_at-x.starts_at),x.ends_at),
    released_at=CASE WHEN x.state='RELEASED' AND d.exam_start IS NOT NULL
                     THEN GREATEST(x.released_at,d.exam_start+(x.ends_at-x.starts_at)) ELSE x.released_at END,
    state=CASE WHEN x.state='DRAFT' AND d.exam_start BETWEEN CURRENT_TIMESTAMP AND CURRENT_TIMESTAMP+INTERVAL '31 days'
               THEN 'SCHEDULED' ELSE x.state END,updated_by='SYSTEM'
FROM dates d WHERE x.id=d.id;

INSERT INTO college_exam(id,offering_code,title,kind,room,starts_at,ends_at,max_score,pass_score,state,
                         assessment,created_by,updated_by)
SELECT gen_random_uuid(),p.code,p.name||' · End-sem practical','REGULAR','Demo Practical Lab',
       exam.starts,exam.starts+INTERVAL '2 hours',100,40,
       CASE WHEN exam.starts BETWEEN CURRENT_TIMESTAMP AND CURRENT_TIMESTAMP+INTERVAL '31 days' THEN 'SCHEDULED'
            ELSE 'DRAFT' END,'END_SEM_PRACTICAL','SYSTEM','SYSTEM'
FROM demo_assessment_papers p
CROSS JOIN LATERAL (
    SELECT (((p.finals+7+p.paper_order/2)::timestamp+make_interval(hours=>9+4*mod(p.paper_order,2)))
        AT TIME ZONE 'Asia/Kolkata') AS starts
) exam
WHERE p.term_code LIKE 'demo-term-%' AND p.course_kind='PRACTICAL' AND NOT EXISTS (
    SELECT 1 FROM college_exam x WHERE x.offering_code=p.code
    AND x.kind='REGULAR' AND x.assessment='END_SEM_PRACTICAL' AND x.state<>'CANCELLED'
);
