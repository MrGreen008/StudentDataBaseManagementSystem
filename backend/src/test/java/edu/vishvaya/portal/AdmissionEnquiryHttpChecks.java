package edu.vishvaya.portal;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import edu.vishvaya.portal.service.PortalMailService;
import edu.vishvaya.portal.service.PortalDocumentService.Document;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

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
                    (id, full_name, phone_number, email, message, privacy_consent, created_by, updated_by)
                VALUES ('1234567890ABCDEF', 'Existing synthetic applicant', '9999999998',
                        'admissions-test@example.test', 'Pre-upgrade enquiry', TRUE, 'PUBLIC', 'PUBLIC')
                """);
    }

    static void verify(Request request, HttpClient admin, String adminCsrf, HttpClient faculty, String facultyCsrf,
                       JdbcTemplate jdbc, UUID adminId, PortalMailService mail) throws Exception {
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
        verifyReplies(request, admin, adminCsrf, faculty, facultyCsrf, anonymous, jdbc, mail);
    }

    private static void verifyReplies(Request request, HttpClient admin, String adminCsrf, HttpClient faculty,
                                      String facultyCsrf, HttpClient anonymous, JdbcTemplate jdbc, PortalMailService mail)
            throws Exception {
        String path = EXISTING_PATH + "/replies";
        String contentType = "multipart/form-data; boundary=EnquiryTestBoundary";
        String recipient = "admissions-test@example.test";
        String subject = "Vishvaya admission enquiry " + EXISTING_REFERENCE;
        String text = "Please send your marksheet.";
        String attachment = "%PDF-1.7\nSynthetic document";
        String form = multipart(UUID.randomUUID(), text, attachment);
        assertEquals(401, request.send(anonymous, "GET", path, "", null, null).statusCode());
        assertEquals(403, request.send(faculty, "POST", path, form, contentType, null).statusCode());
        assertEquals(400, request.send(faculty, "POST", path, multipart(UUID.randomUUID(), " ", null),
                contentType, facultyCsrf).statusCode());
        assertEquals(400, request.send(faculty, "POST", path, multipart(UUID.randomUUID(), text, "Invalid PDF"),
                contentType, facultyCsrf).statusCode());
        assertEquals(201, request.send(faculty, "POST", path, form, contentType, facultyCsrf).statusCode());
        assertEquals(409, request.send(faculty, "POST", path, form, contentType, facultyCsrf).statusCode());
        var document = ArgumentCaptor.forClass(Document.class);
        org.mockito.Mockito.verify(mail).sendDocument(eq(recipient), eq(subject), eq(text), document.capture());
        assertEquals("instructions.pdf", document.getValue().name());
        assertArrayEquals(attachment.getBytes(java.nio.charset.StandardCharsets.UTF_8), document.getValue().bytes());
        var history = request.send(admin, "GET", path, "", null, null);
        assertTrue(history.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        assertTrue(history.body().contains("\"delivery_status\":\"SENT\""));
        assertTrue(history.body().contains(text));

        String failed = "Synthetic mail failure";
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Mail unavailable"))
                .when(mail).send(recipient, subject, failed);
        String attempt = multipart(UUID.randomUUID(), failed, null);
        assertEquals(503, request.send(admin, "POST", path, attempt, contentType, adminCsrf).statusCode());
        assertEquals(409, request.send(admin, "POST", path, attempt, contentType, adminCsrf).statusCode());
        assertTrue(request.send(faculty, "GET", path, "", null, null).body().contains("\"delivery_status\":\"UNCONFIRMED\""));
        org.mockito.Mockito.verify(mail).send(recipient, subject, failed);
        String noEmail = jdbc.queryForObject("SELECT id FROM admission_enquiry WHERE full_name='Synthetic visitor'", String.class);
        assertEquals(400, request.send(admin, "POST", INBOX + "/" + noEmail + "/replies",
                multipart(UUID.randomUUID(), text, null), contentType, adminCsrf).statusCode());
    }

    private static String multipart(UUID id, String message, String pdf) {
        String boundary = "--EnquiryTestBoundary";
        String body = boundary + "\r\nContent-Disposition: form-data; name=\"id\"\r\n\r\n" + id + "\r\n"
                + boundary + "\r\nContent-Disposition: form-data; name=\"message\"\r\n\r\n" + message + "\r\n";
        if (pdf != null) {
            body += boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"instructions.pdf\"\r\n"
                    + "Content-Type: application/pdf\r\n\r\n" + pdf + "\r\n";
        }
        return body + boundary + "--\r\n";
    }
}
