package edu.vishvaya.portal.persistence;

import edu.vishvaya.portal.api.EnquiryRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class EnquiryRepository {

    private static final int REFERENCE_GENERATION_ATTEMPTS = 3;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;

    public EnquiryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id AS reference, full_name, phone_number, email, programme_of_interest, message,
                       status, created_at, updated_at, revision
                FROM admission_enquiry ORDER BY created_at DESC, id DESC
                """);
    }

    public boolean updateStatus(String reference, String status, long revision, String actor) {
        return jdbc.update("""
                UPDATE admission_enquiry SET status=?, updated_by=?, revision=revision+1
                WHERE id=? AND revision=?
                """, status, actor, reference, revision) == 1;
    }

    public boolean exists(String reference) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM admission_enquiry WHERE id=?)", Boolean.class, reference));
    }

    public List<Map<String, Object>> replies(String reference) {
        return jdbc.queryForList("""
                SELECT r.message, r.attachment_name, r.delivery_status, r.created_at, r.sent_at,
                       a.display_name AS author
                FROM admission_enquiry_reply r LEFT JOIN portal_account a ON a.id::text=r.created_by
                WHERE r.enquiry_reference=? ORDER BY r.created_at DESC,r.id DESC
                """, reference);
    }

    public String recipient(String reference) {
        return jdbc.query("SELECT COALESCE(email,'') FROM admission_enquiry WHERE id=?",
                (rs, row) -> rs.getString(1), reference).stream().findFirst().orElse(null);
    }

    public boolean startReply(String reference, UUID id, String message, String attachmentName, String actor) {
        return jdbc.update("""
                INSERT INTO admission_enquiry_reply
                    (id, enquiry_reference, message, attachment_name, delivery_status, created_by, updated_by)
                VALUES (?,?,?,?, 'UNCONFIRMED',?,?) ON CONFLICT (id) DO NOTHING
                """, id, reference, message, attachmentName, actor, actor) == 1;
    }

    public void markReplySent(UUID id, String actor) {
        jdbc.update("""
                UPDATE admission_enquiry_reply SET delivery_status='SENT', sent_at=CURRENT_TIMESTAMP, updated_by=?
                WHERE id=?
                """, actor, id);
    }

    public SavedEnquiry save(EnquiryRequest request) {
        OffsetDateTime receivedAt = OffsetDateTime.now();
        String sql = """
                INSERT INTO admission_enquiry
                    (id, full_name, phone_number, email, programme_of_interest,
                     message, privacy_consent, status, created_at, updated_at,
                     created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'NEW', ?, ?, 'PUBLIC', 'PUBLIC')
                ON CONFLICT (id) DO NOTHING
                """;

        for (int attempt = 0; attempt < REFERENCE_GENERATION_ATTEMPTS; attempt++) {
            String reference = generateReference();
            int inserted = jdbc.update(sql,
                    reference,
                    request.fullName().trim(),
                    request.phoneNumber().trim(),
                    request.email() == null || request.email().isBlank() ? null : request.email().trim(),
                    request.programmeOfInterest() == null ? null : request.programmeOfInterest().trim(),
                    request.message().trim(),
                    request.privacyConsent(),
                    receivedAt,
                    receivedAt
            );
            if (inserted == 1) {
                return new SavedEnquiry(reference, receivedAt);
            }
        }

        throw new IllegalStateException("Could not generate a unique enquiry reference.");
    }

    private String generateReference() {
        byte[] randomBytes = new byte[8];
        SECURE_RANDOM.nextBytes(randomBytes);
        return HexFormat.of().withUpperCase().formatHex(randomBytes);
    }
}
