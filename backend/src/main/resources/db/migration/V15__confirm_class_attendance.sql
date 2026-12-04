ALTER TABLE academic_session
    ADD COLUMN attendance_confirmed_at TIMESTAMPTZ,
    ADD COLUMN attendance_confirmed_by VARCHAR(100),
    ADD CONSTRAINT academic_session_attendance_confirmation CHECK (
        (attendance_confirmed_at IS NULL) = (attendance_confirmed_by IS NULL)
    );

DROP INDEX academic_session_attendance_due;
CREATE INDEX academic_session_attendance_due ON academic_session(ends_at,id)
WHERE state='SCHEDULED' AND auto_close_attendance AND attendance_confirmed_at<=ends_at;
