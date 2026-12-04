ALTER TABLE portal_account ADD COLUMN owner BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE portal_account ADD CHECK (NOT owner OR (role='ADMIN' AND enabled));
CREATE UNIQUE INDEX portal_account_one_owner ON portal_account (owner) WHERE owner;
UPDATE portal_account SET owner=TRUE
WHERE id=(SELECT id FROM portal_account WHERE role='ADMIN' AND enabled ORDER BY created_at,id LIMIT 1);

CREATE TABLE staff_access_request (
    id UUID PRIMARY KEY,
    login VARCHAR(100) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    full_name_key VARCHAR(120) NOT NULL,
    email VARCHAR(254) NOT NULL,
    mobile_number VARCHAR(20) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('FACULTY','ADMIN')),
    state VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','APPROVED','DECLINED')),
    decision_message VARCHAR(1000),
    reviewed_by UUID REFERENCES portal_account(id),
    reviewed_at TIMESTAMPTZ,
    created_account_id UUID REFERENCES portal_account(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(100) NOT NULL DEFAULT 'PUBLIC',
    updated_by VARCHAR(100) NOT NULL DEFAULT 'PUBLIC',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX staff_access_pending_login ON staff_access_request (login) WHERE state='PENDING';
CREATE UNIQUE INDEX staff_access_pending_email ON staff_access_request (email) WHERE state='PENDING';
CREATE UNIQUE INDEX staff_access_pending_person ON staff_access_request (full_name_key,mobile_number) WHERE state='PENDING';
CREATE TRIGGER staff_access_request_updated BEFORE UPDATE ON staff_access_request
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();

CREATE TABLE staff_presence (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES portal_account(id),
    campus_date DATE NOT NULL,
    checked_in_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    available_until TIME NOT NULL,
    checked_out_at TIMESTAMPTZ,
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (checked_out_at IS NULL OR checked_out_at >= checked_in_at)
);
CREATE UNIQUE INDEX staff_presence_open ON staff_presence(account_id,campus_date) WHERE checked_out_at IS NULL;
CREATE TRIGGER staff_presence_updated BEFORE UPDATE ON staff_presence
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();
