package edu.vishvaya.portal.persistence;

import edu.vishvaya.portal.api.EnquiryRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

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
