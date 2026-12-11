CREATE TABLE campus_festival_holiday (
    holiday_on DATE NOT NULL,
    name VARCHAR(140) NOT NULL,
    source VARCHAR(250) NOT NULL,
    PRIMARY KEY (holiday_on,name)
);

INSERT INTO campus_festival_holiday (holiday_on,name,source)
SELECT holiday_on::date,name,'https://maharashtra.gov.in/site/Upload/pdf/Public-Holiday-2026.pdf'
FROM (VALUES
    ('2026-02-15','Maha Shivaratri'),('2026-03-03','Holi'),('2026-03-19','Gudi Padwa'),
    ('2026-03-21','Eid al-Fitr'),('2026-03-26','Ram Navami'),('2026-03-31','Mahavir Jayanti'),
    ('2026-04-03','Good Friday'),('2026-05-01','Buddha Purnima'),('2026-05-28','Eid al-Adha'),
    ('2026-06-26','Muharram'),('2026-08-15','Parsi New Year'),('2026-08-26','Eid-e-Milad'),
    ('2026-09-14','Ganesh Chaturthi'),('2026-10-20','Dussehra'),
    ('2026-11-08','Diwali · Lakshmi Puja'),('2026-11-10','Diwali · Bali Pratipada'),
    ('2026-11-24','Guru Nanak Jayanti'),('2026-12-25','Christmas')
) festival(holiday_on,name);

CREATE TABLE weekly_timetable_slot (
    id UUID PRIMARY KEY,
    offering_code VARCHAR(20) NOT NULL REFERENCES course_offering(code),
    instructor_id UUID NOT NULL REFERENCES portal_account(id),
    weekday SMALLINT NOT NULL CHECK (weekday BETWEEN 1 AND 5),
    start_time TIME NOT NULL,
    end_time TIME NOT NULL CHECK (end_time > start_time),
    room VARCHAR(80) NOT NULL,
    active BOOLEAN NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TRIGGER weekly_timetable_slot_updated_at BEFORE UPDATE ON weekly_timetable_slot
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();

ALTER TABLE academic_session ADD COLUMN weekly_slot_id UUID REFERENCES weekly_timetable_slot(id);
CREATE UNIQUE INDEX academic_session_weekly_start ON academic_session (weekly_slot_id,starts_at);
ALTER TABLE academic_term ADD COLUMN attendance_closed_at TIMESTAMPTZ, ADD COLUMN attendance_closed_by VARCHAR(100);

CREATE TABLE attendance_mark_archive (
    LIKE attendance_mark INCLUDING DEFAULTS INCLUDING CONSTRAINTS INCLUDING INDEXES,
    archived_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (session_id) REFERENCES academic_session(id),
    FOREIGN KEY (student_id) REFERENCES portal_account(id)
);
CREATE INDEX attendance_mark_archive_student ON attendance_mark_archive (student_id);
ALTER TABLE attendance_report DROP CONSTRAINT attendance_report_session_id_student_id_fkey;
ALTER TABLE attendance_report ADD FOREIGN KEY (session_id) REFERENCES academic_session(id),
    ADD FOREIGN KEY (student_id) REFERENCES portal_account(id);

CREATE VIEW attendance_records AS
    SELECT session_id,student_id,mark,revision FROM attendance_mark
    UNION ALL
    SELECT session_id,student_id,mark,revision FROM attendance_mark_archive;

ALTER TABLE college_exam ADD COLUMN assessment VARCHAR(20) NOT NULL DEFAULT 'OTHER'
    CHECK (assessment IN ('MIDTERM_1','MIDTERM_2','RE_MIDTERM','END_SEM','END_SEM_PRACTICAL','OTHER')),
    ADD COLUMN makeup_exam_for UUID REFERENCES college_exam(id),
    ADD CHECK ((assessment='RE_MIDTERM')=(makeup_exam_for IS NOT NULL) AND id IS DISTINCT FROM makeup_exam_for);
CREATE UNIQUE INDEX college_exam_one_makeup ON college_exam (makeup_exam_for) WHERE state <> 'CANCELLED';

UPDATE college_exam SET assessment=CASE
    WHEN kind='BACKLOG' THEN 'OTHER'
    WHEN title ILIKE '%end%term%' AND (title ILIKE '%practical%' OR title ILIKE '%lab%') THEN 'END_SEM_PRACTICAL'
    WHEN title ILIKE '%end%term%' OR title ILIKE '%end%sem%' THEN 'END_SEM'
    WHEN title ~* 'mid[ -]?term[ -]+(2|II)([^[:alnum:]]|$)' THEN 'MIDTERM_2'
    WHEN title ILIKE '%midterm%' THEN 'MIDTERM_1'
    ELSE 'OTHER' END;

-- A row with no score records an explicitly missed exam.
ALTER TABLE exam_result ALTER COLUMN score DROP NOT NULL;
