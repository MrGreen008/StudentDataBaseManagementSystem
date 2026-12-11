ALTER TABLE academic_term ADD COLUMN semester_number SMALLINT CHECK (semester_number BETWEEN 1 AND 12);
ALTER TABLE college_course ADD COLUMN course_kind VARCHAR(12)
    CHECK (course_kind IN ('THEORY','PRACTICAL','PROJECT','HONOURS','MINOR'));

ALTER TABLE student_profile ADD COLUMN enrollment_number VARCHAR(35),
    ADD COLUMN date_of_birth DATE,
    ADD COLUMN advisor_account_id UUID REFERENCES portal_account(id);
CREATE UNIQUE INDEX student_profile_enrollment_number ON student_profile (lower(enrollment_number))
    WHERE enrollment_number IS NOT NULL;

CREATE TABLE student_portfolio (
    account_id UUID PRIMARY KEY REFERENCES portal_account(id),
    bio VARCHAR(700) NOT NULL DEFAULT '',
    photo_data BYTEA,
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TRIGGER student_portfolio_updated_at BEFORE UPDATE ON student_portfolio
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();

ALTER TABLE portal_notice ADD COLUMN event_on DATE;
ALTER TABLE portal_notice DROP CONSTRAINT portal_notice_topic_check;
ALTER TABLE portal_notice ADD CONSTRAINT portal_notice_topic_check CHECK
    (topic IN ('GENERAL','TIMETABLE','EXAM_DATES','HOLIDAY','PRACTICAL','EXAM_FORMS','ACADEMIC_EVENT'));
