CREATE TABLE admission_enquiry_reply (
    id UUID PRIMARY KEY,
    enquiry_reference VARCHAR(16) NOT NULL REFERENCES admission_enquiry(id),
    message VARCHAR(5000) NOT NULL,
    attachment_name VARCHAR(174),
    delivery_status VARCHAR(16) NOT NULL CHECK (delivery_status IN ('UNCONFIRMED', 'SENT')),
    sent_at TIMESTAMPTZ,
    created_by VARCHAR(100) NOT NULL,
    updated_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX admission_enquiry_reply_history ON admission_enquiry_reply (enquiry_reference, created_at DESC);

CREATE TRIGGER admission_enquiry_reply_updated_at BEFORE UPDATE ON admission_enquiry_reply
    FOR EACH ROW EXECUTE FUNCTION set_row_updated_at();
