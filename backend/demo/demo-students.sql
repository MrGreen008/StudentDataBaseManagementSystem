-- Starting point for the fictional 2026 teaching scenario on a fresh local database.
INSERT INTO portal_account(id,login,display_name,password_hash,role,created_by,updated_by)
SELECT id,login,name,password_hash,CASE WHEN stage=0 THEN 'FACULTY' ELSE 'STUDENT' END,'SYSTEM','SYSTEM'
FROM demo_people;

INSERT INTO college_program(code,name,department_code,created_by,updated_by)
VALUES ('demo-btech-cse','BTech Computer Science and Engineering','cse','SYSTEM','SYSTEM');

INSERT INTO college_cohort(code,name,program_code,created_by,updated_by)
SELECT 'demo-cohort-'||stage,CASE WHEN stage=5 THEN 'Incoming BTech CSE' ELSE 'BTech CSE · Year '||stage END,
       'demo-btech-cse','SYSTEM','SYSTEM'
FROM demo_people WHERE stage>0;

INSERT INTO academic_term(code,name,starts_on,ends_on,semester_number,created_by,updated_by)
SELECT 'demo-term-'||stage,CASE WHEN stage=5 THEN 'Orientation and first term' ELSE 'Year '||stage||' · Current term' END,
       CASE WHEN stage=5 THEN DATE '2027-01-04' ELSE DATE '2026-07-20' END,
       CASE WHEN stage=5 THEN DATE '2027-06-07' ELSE DATE '2027-02-01' END,
       (ARRAY[1,3,5,8,1])[stage],'SYSTEM','SYSTEM'
FROM demo_people WHERE stage>0;

INSERT INTO faculty_profile(code,name,account_id,department_code,created_by,updated_by)
SELECT 'demo-instructor',name,id,'cse','SYSTEM','SYSTEM' FROM demo_people WHERE stage=0;

INSERT INTO student_profile(code,name,account_id,cohort_code,enrollment_number,advisor_account_id,created_by,updated_by)
SELECT 'demo-profile-'||p.stage,p.name,p.id,'demo-cohort-'||p.stage,'VIT-DEMO-CSE-00'||p.stage,a.id,'SYSTEM','SYSTEM'
FROM demo_people p JOIN demo_people a ON a.stage=0 WHERE p.stage>0;

CREATE TEMP TABLE demo_initial_courses ON COMMIT DROP AS
SELECT * FROM (VALUES
    (1,'demo-offer-1-1','Introduction to Programming','THEORY'),
    (1,'demo-offer-1-2','Engineering Mathematics','THEORY'),
    (2,'demo-offer-2-1','Data Structures','THEORY'),
    (2,'demo-offer-2-2','Database Systems','THEORY'),
    (3,'demo-offer-3-1','Computer Networks','THEORY'),
    (3,'demo-offer-3-2','Machine Learning','THEORY'),
    (4,'demo-offer-4-1','Cloud Computing','THEORY'),
    (4,'demo-offer-4-2','Capstone Project','PROJECT'),
    (4,'demo-live-4-1','Software Architecture','THEORY'),
    (4,'demo-live-4-2','Technology Entrepreneurship','THEORY'),
    (4,'demo-live-4-3','Responsible AI','THEORY'),
    (4,'demo-live-4-4','Cloud Computing Lab','PRACTICAL'),
    (4,'demo-live-4-5','Systems Integration Lab','PRACTICAL'),
    (4,'demo-live-4-6','Applied Security Studio','PRACTICAL'),
    (4,'demo-live-4-7','Portfolio Engineering Lab','PRACTICAL'),
    (4,'demo-live-4-8','Cloud Systems Research','HONOURS'),
    (5,'demo-offer-5-1','Campus Orientation','THEORY'),
    (5,'demo-offer-5-2','Computing Fundamentals','THEORY')
) AS courses(stage,code,title,kind);

INSERT INTO college_course(code,name,department_code,course_kind,created_by,updated_by)
SELECT code,title,'cse',kind,'SYSTEM','SYSTEM' FROM demo_initial_courses;

INSERT INTO course_offering(code,name,course_code,cohort_code,term_code,created_by,updated_by)
SELECT code,title,code,'demo-cohort-'||stage,'demo-term-'||stage,'SYSTEM','SYSTEM'
FROM demo_initial_courses;

INSERT INTO academic_enrollment(offering_code,student_id,starts_on,ends_on,created_by,updated_by)
SELECT c.code,p.id,t.starts_on,t.ends_on,'SYSTEM','SYSTEM'
FROM demo_initial_courses c JOIN demo_people p ON p.stage=c.stage JOIN academic_term t ON t.code='demo-term-'||c.stage;
