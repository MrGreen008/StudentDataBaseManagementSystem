CREATE TABLE teaching_request (
    id UUID PRIMARY KEY,
    faculty_id UUID NOT NULL REFERENCES portal_account(id),
    offering_code VARCHAR(20) NOT NULL REFERENCES course_offering(code),
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'DECLINED')),
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX teaching_request_pending ON teaching_request (faculty_id, offering_code)
    WHERE status = 'PENDING';
CREATE TRIGGER teaching_request_updated_at BEFORE UPDATE ON teaching_request
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();
