ALTER TABLE academic_session ADD COLUMN auto_close_attendance BOOLEAN NOT NULL DEFAULT TRUE;

-- Existing historical gaps have no evidence that the class took place.
UPDATE academic_session SET auto_close_attendance=FALSE
WHERE state='SCHEDULED' AND ends_at<=CURRENT_TIMESTAMP;

CREATE INDEX academic_session_attendance_due ON academic_session(ends_at,id)
WHERE state='SCHEDULED' AND auto_close_attendance;

CREATE TABLE attendance_correction (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES academic_session(id),
    student_id UUID NOT NULL REFERENCES portal_account(id),
    old_mark VARCHAR(8) NOT NULL CHECK (old_mark IN ('PRESENT','ABSENT')),
    new_mark VARCHAR(8) NOT NULL CHECK (new_mark IN ('PRESENT','ABSENT')),
    reason VARCHAR(500) NOT NULL CHECK (length(trim(reason))>0),
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (old_mark<>new_mark)
);
CREATE INDEX attendance_correction_register ON attendance_correction(session_id,student_id);
