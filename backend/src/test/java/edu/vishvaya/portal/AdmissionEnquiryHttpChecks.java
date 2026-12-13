package edu.vishvaya.portal;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

final class AdmissionEnquiryHttpChecks {
    static final String INBOX = "/api/staff/admission-enquiries";
    private static final String EXISTING_REFERENCE = "1234567890ABCDEF";
    static final String EXISTING_PATH = INBOX + "/" + EXISTING_REFERENCE;
    private static final String JSON = "application/json";

    @FunctionalInterface
    interface Request {
        HttpResponse<String> send(HttpClient client, String method, String url, String body,
                                  String contentType, String csrf) throws Exception;
    }

    static void seedExisting(Statement statement) throws SQLException {
        statement.executeUpdate("""
                INSERT INTO admission_enquiry
                    (id, full_name, phone_number, message, privacy_consent, created_by, updated_by)
                VALUES ('1234567890ABCDEF', 'Existing synthetic applicant', '9999999998',
                        'Pre-upgrade enquiry', TRUE, 'PUBLIC', 'PUBLIC')
                """);
    }

    static void verify(Request request, HttpClient admin, String adminCsrf, HttpClient faculty, String facultyCsrf,
                       JdbcTemplate jdbc, UUID adminId) throws Exception {
        var anonymous = HttpClient.newHttpClient();
        assertEquals(401, request.send(anonymous, "GET", INBOX, "", null, null).statusCode());
        String enquiry = """
                {"fullName":"Synthetic visitor","phoneNumber":"9999999999",
                 "message":"Synthetic test enquiry","privacyConsent":true}
                """;
        assertEquals(201, request.send(anonymous, "POST", "/api/public/enquiries", enquiry, JSON, null).statusCode());
        assertEquals("PUBLIC", jdbc.queryForObject("""
                SELECT created_by FROM admission_enquiry WHERE full_name='Synthetic visitor'
                """, String.class));

        var adminList = request.send(admin, "GET", INBOX, "", null, null);
        assertEquals(200, adminList.statusCode());
        assertTrue(adminList.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        assertTrue(adminList.body().contains("Pre-upgrade enquiry"));
        assertTrue(adminList.body().contains("Synthetic test enquiry"));
        assertFalse(adminList.body().contains("created_by"));
        assertEquals(200, request.send(faculty, "GET", INBOX, "", null, null).statusCode());

        String inReview = "{\"status\":\"IN_REVIEW\",\"revision\":0}";
        assertEquals(403, request.send(faculty, "PUT", EXISTING_PATH, inReview, JSON, null).statusCode());
        assertEquals(204, request.send(faculty, "PUT", EXISTING_PATH, inReview, JSON, facultyCsrf).statusCode());
        assertTrue(request.send(admin, "GET", INBOX, "", null, null).body().contains("\"status\":\"IN_REVIEW\""));
        assertEquals(409, request.send(admin, "PUT", EXISTING_PATH, inReview, JSON, adminCsrf).statusCode());
        assertEquals(400, request.send(admin, "PUT", EXISTING_PATH,
                "{\"status\":\"NEW\",\"revision\":1}", JSON, adminCsrf).statusCode());
        assertEquals(204, request.send(admin, "PUT", EXISTING_PATH,
                "{\"status\":\"RESOLVED\",\"revision\":1}", JSON, adminCsrf).statusCode());
        assertTrue(request.send(faculty, "GET", INBOX, "", null, null).body().contains("\"status\":\"RESOLVED\""));
        assertEquals(adminId.toString(), jdbc.queryForObject(
                "SELECT updated_by FROM admission_enquiry WHERE id=?", String.class, EXISTING_REFERENCE));
    }
}
