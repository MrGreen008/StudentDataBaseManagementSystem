CREATE TABLE faculty_portfolio (
    account_id UUID PRIMARY KEY REFERENCES portal_account(id),
    bio VARCHAR(2000),
    interests VARCHAR(1000),
    publications VARCHAR(4000),
    research VARCHAR(4000),
    patents VARCHAR(4000),
    photo_data BYTEA,
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TRIGGER faculty_portfolio_updated BEFORE UPDATE ON faculty_portfolio
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();

CREATE TABLE exam_duty (
    exam_id UUID NOT NULL REFERENCES college_exam(id),
    account_id UUID NOT NULL REFERENCES portal_account(id),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (exam_id, account_id)
);
CREATE INDEX exam_duty_faculty ON exam_duty(account_id) WHERE active;
CREATE TRIGGER exam_duty_updated BEFORE UPDATE ON exam_duty
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();

CREATE TABLE staff_punch_request (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES portal_account(id),
    punch VARCHAR(12) NOT NULL CHECK (punch IN ('CHECK_IN','CHECK_OUT')),
    occurred_at TIMESTAMPTZ NOT NULL,
    campus_date DATE NOT NULL,
    available_until TIME,
    reason VARCHAR(500),
    source VARCHAR(8) NOT NULL CHECK (source IN ('PORTAL','DEVICE')),
    state VARCHAR(8) NOT NULL CHECK (state IN ('PENDING','APPROVED','DECLINED')),
    reviewed_by UUID REFERENCES portal_account(id),
    reviewed_at TIMESTAMPTZ,
    decision_note VARCHAR(500),
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK ((punch='CHECK_IN')=(available_until IS NOT NULL))
);
CREATE UNIQUE INDEX staff_punch_pending ON staff_punch_request(account_id,campus_date,punch) WHERE state='PENDING';
CREATE INDEX staff_punch_account ON staff_punch_request(account_id,occurred_at DESC);
CREATE TRIGGER staff_punch_updated BEFORE UPDATE ON staff_punch_request
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();
