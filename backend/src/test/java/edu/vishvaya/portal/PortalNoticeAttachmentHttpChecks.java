package edu.vishvaya.portal;

import java.net.http.HttpClient;
import java.time.OffsetDateTime;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

final class PortalNoticeAttachmentHttpChecks {
    static void submit(AdmissionEnquiryHttpChecks.Request request, HttpClient admin, String adminCsrf,
                       HttpClient faculty, String facultyCsrf, UUID notice, String pdf, OffsetDateTime publishAt)
            throws Exception {
        String api = "/api/staff/portal-notices";
        String contentType = "multipart/form-data; boundary=NoticeTestBoundary";
        String payload = """
                {"title":"Synthetic faculty notice","summary":"Students in the assigned cohort only",
                 "audience":"STUDENT","cohortCode":"2026","published":true,"publishedAt":"%s"}
                """.formatted(publishAt);
        UUID invalid = UUID.randomUUID();
        assertEquals(400, request.send(admin, "PUT", api + "/" + invalid, multipart(payload, "Invalid PDF"),
                contentType, adminCsrf).statusCode());
        assertFalse(request.send(admin, "GET", api, "", null, null).body().contains(invalid.toString()));
        String valid = multipart(payload, pdf);
        assertEquals(403, request.send(faculty, "PUT", api + "/" + notice, valid, contentType, null).statusCode());
        assertEquals(204, request.send(faculty, "PUT", api + "/" + notice, valid, contentType, facultyCsrf).statusCode());
        assertTrue(request.send(admin, "GET", api, "", null, null).body().contains("\"approval_status\":\"PENDING\""));
        assertEquals(400, request.send(admin, "PUT", api + "/" + notice,
                multipart(payload.replace("Synthetic faculty notice", "Invalid replacement"), "Invalid PDF"),
                contentType, adminCsrf).statusCode());
        assertFalse(request.send(admin, "GET", api, "", null, null).body().contains("Invalid replacement"));
    }

    private static String multipart(String request, String pdf) {
        return "--NoticeTestBoundary\r\nContent-Disposition: form-data; name=\"notice\"\r\n"
                + "Content-Type: application/json\r\n\r\n" + request + "\r\n"
                + "--NoticeTestBoundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"official.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n" + pdf + "\r\n--NoticeTestBoundary--\r\n";
    }
}
