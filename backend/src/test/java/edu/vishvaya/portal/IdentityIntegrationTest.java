package edu.vishvaya.portal;

import edu.vishvaya.portal.api.AccountRequests;
import edu.vishvaya.portal.service.AccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "R2_TEST_DATABASE_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IdentityIntegrationTest {
    @LocalServerPort int port;
    @Autowired AccountService accounts;
    @Autowired JdbcTemplate jdbc;
    @Autowired edu.vishvaya.portal.service.CollegeService college;
    @Autowired edu.vishvaya.portal.service.NoticeService notices;
    @Autowired edu.vishvaya.portal.service.PortalNoticeService portalNotices;
    @Autowired edu.vishvaya.portal.service.PortalDocumentService documents;
    @Autowired edu.vishvaya.portal.service.RegistrationService registration;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    edu.vishvaya.portal.service.PortalMailService mail;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry properties) throws java.sql.SQLException {
        // Exercise each upgrade over the data already present at that release.
        org.flywaydb.core.Flyway.configure()
                .dataSource(System.getenv("R2_TEST_DATABASE_URL"), "postgres",
                        System.getenv("R2_TEST_DATABASE_PASSWORD"))
                .locations("classpath:db/migration").target("3").load().migrate();
        org.flywaydb.core.Flyway.configure()
                .dataSource(System.getenv("R2_TEST_DATABASE_URL"), "postgres",
                        System.getenv("R2_TEST_DATABASE_PASSWORD"))
                .locations("classpath:db/migration").target("7").load().migrate();
        try (var connection = java.sql.DriverManager.getConnection(System.getenv("R2_TEST_DATABASE_URL"),
                "postgres", System.getenv("R2_TEST_DATABASE_PASSWORD"));
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO portal_notice (id,title,summary,audience,published_at,created_by,updated_by)
                    VALUES ('aa9790db-0e5d-4d1f-8487-ff35fb33ad57','Existing notice','Pre-upgrade draft',
                        'ADMIN',CURRENT_TIMESTAMP,'SYSTEM','SYSTEM')
                    """);
            AdmissionEnquiryHttpChecks.seedExisting(statement);
        }
        org.flywaydb.core.Flyway.configure()
                .dataSource(System.getenv("R2_TEST_DATABASE_URL"), "postgres",
                        System.getenv("R2_TEST_DATABASE_PASSWORD"))
                .locations("classpath:db/migration").target("11").load().migrate();
        properties.add("spring.datasource.url", () -> System.getenv("R2_TEST_DATABASE_URL"));
        properties.add("spring.datasource.username", () -> "postgres");
        properties.add("spring.datasource.password", () -> System.getenv("R2_TEST_DATABASE_PASSWORD"));
        properties.add("spring.cache.type", () -> "none");
        properties.add("PORTAL_BOOTSTRAP_LOGIN", () -> "");
    }

    private final CookieManager cookies = new CookieManager();
    private final HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build();

    private HttpResponse<String> call(HttpClient client, String method, String path,
                                      String body, String contentType, String csrf) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        if (contentType != null) builder.header("Content-Type", contentType);
        if (csrf != null) builder.header("X-CSRF-TOKEN", csrf);
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token() throws Exception {
        return token(browser);
    }

    private String token(HttpClient client) throws Exception {
        var response = call(client, "GET", "/api/auth/csrf", "", null, null);
        assertEquals(200, response.statusCode());
        return response.body().split("\"token\":\"")[1].split("\"")[0];
    }

    private int login(String username, String password) throws Exception {
        return call(browser, "POST", "/api/auth/login", "username=" + username + "&password=" + password
                + "&portalRole=" + (username.toLowerCase().startsWith("student")?"STUDENT":"ADMIN"),
                "application/x-www-form-urlencoded", token()).statusCode();
    }

    @Test
    void identityLifecycleAndAuthorization() throws Exception {
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM campus_announcement", Long.class) > 0);
        assertEquals("GENERAL", jdbc.queryForObject("""
                SELECT topic FROM portal_notice WHERE id='aa9790db-0e5d-4d1f-8487-ff35fb33ad57'
                """, String.class));
        String temporary = UUID.randomUUID().toString();
        String permanent = UUID.randomUUID().toString();
        accounts.bootstrap("first.admin", temporary);
        var admin = accounts.list().getFirst();
        accounts.bootstrap("ignored.admin", UUID.randomUUID().toString());
        assertEquals(1, accounts.list().size());
        assertEquals(401, call(browser, "GET", "/api/admin/accounts", "", null, null).statusCode());
        assertEquals(200, call(browser, "GET", "/portal-help.js", "", null, null).statusCode());
        assertEquals(200, call(browser, "GET", "/portal-help.css", "", null, null).statusCode());
        assertEquals(401, call(browser, "GET", "/api/student/services/offices", "", null, null).statusCode());
        assertEquals(403, call(browser, "POST", "/api/auth/login", "", null, null).statusCode());
        token();
        String anonymousSession = cookies.getCookieStore().getCookies().getFirst().getValue();
        assertEquals(204, login("FIRST.ADMIN", temporary));
        assertNotEquals(anonymousSession, cookies.getCookieStore().getCookies().getFirst().getValue());
        assertEquals(403, call(browser, "GET", "/api/admin/accounts", "", null, null).statusCode());
        assertEquals(200, call(browser, "GET", "/api/auth/me", "", null, null).statusCode());
        assertEquals(403, call(browser, "GET", "/api/auth/profile", "", null, null).statusCode());
        assertEquals(403, call(browser, "POST", "/api/auth/contact", "{\"email\":\"test@example.test\"}",
                "application/json", token()).statusCode());
        assertEquals(200, call(browser, "GET", "/", "", null, null).statusCode());

        String change = "{\"currentPassword\":\"" + temporary + "\",\"newPassword\":\"" + permanent + "\"}";
        assertEquals(403, call(browser, "POST", "/api/auth/password", change, "application/json", null).statusCode());
        assertEquals(204, call(browser, "POST", "/api/auth/password", change, "application/json", token()).statusCode());
        assertEquals(401, call(browser, "GET", "/api/auth/me", "", null, null).statusCode());
        assertEquals(204, login("first.admin", permanent));
        var list = call(browser, "GET", "/api/admin/accounts", "", null, null);
        assertEquals(200, list.statusCode());
        assertFalse(list.body().contains("passwordHash"));
        assertTrue(list.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        assertThrows(ResponseStatusException.class, () -> accounts.permissions(admin.id(),
                new AccountRequests.Permissions("STUDENT", true, false), admin.id()));

        String studentPassword = UUID.randomUUID().toString();
        String create = "{\"login\":\"student.one\",\"displayName\":\"Synthetic student\","
                + "\"role\":\"STUDENT\",\"temporaryPassword\":\"" + studentPassword + "\"}";
        assertEquals(201, call(browser, "POST", "/api/admin/accounts", create, "application/json", token()).statusCode());
        assertEquals(409, call(browser, "POST", "/api/admin/accounts", create, "application/json", token()).statusCode());
        var student = accounts.list().stream().filter(account -> account.role().equals("STUDENT")).findFirst().orElseThrow();
        String actor = jdbc.queryForObject("SELECT created_by FROM portal_account WHERE id = ?",
                String.class, student.id());
        assertEquals(admin.id().toString(), actor);
        collegeAndPublication(admin.id(), student.id());
        staffApproval();

        // Reset revokes an already authenticated administrator session.
        accounts.reset(admin.id(), temporary, admin.id());
        assertEquals(401, call(browser, "GET", "/api/admin/accounts", "", null, null).statusCode());
        assertEquals(204, login("student.one", studentPassword));
        String studentPermanent = UUID.randomUUID().toString();
        accounts.changePassword(student.id(), 0, studentPassword, studentPermanent);
        assertEquals(401, call(browser, "GET", "/api/auth/me", "", null, null).statusCode());
        assertEquals(204, login("student.one", studentPermanent));
        assertEquals(200, call(browser, "GET", "/api/student/services/offices", "", null, null).statusCode());
        var results = call(browser, "GET", "/api/student/results", "", null, null);
        assertEquals(200, results.statusCode());
        assertTrue(results.body().contains("\"outcome\":\"PASS\""));
        assertTrue(results.body().contains("Synthetic exam"));
        assertEquals(403, call(browser, "GET", "/api/admin/exams", "", null, null).statusCode());
        var calendar = call(browser, "GET", "/api/student/calendar?month=2026-02-01", "", null, null);
        assertEquals(200, calendar.statusCode());
        assertTrue(calendar.body().contains("Synthetic holiday"));
        assertTrue(calendar.body().contains("Synthetic exam"));
        assertTrue(calendar.body().contains("Maha Shivaratri"));
        assertFalse(calendar.body().contains("Private administrator date"));
        assertEquals(400, call(browser, "GET", "/api/student/calendar?month=2026-02-02", "", null, null).statusCode());
        var totals = call(browser, "GET", "/api/student/academic/attendance-summary", "", null, null);
        assertEquals(200, totals.statusCode());
        assertTrue(totals.body().contains("\"planned_days\":1"));
        assertTrue(totals.body().contains("\"planned\":2"));
        assertTrue(totals.body().contains("\"conducted_days\":0"));
        assertEquals(404, call(browser, "GET", "/api/student/workspace-profile/photo", "", null, null).statusCode());
        assertEquals(403, call(browser, "GET", AdmissionEnquiryHttpChecks.INBOX, "", null, null).statusCode());
        assertEquals(403, call(browser, "PUT", AdmissionEnquiryHttpChecks.EXISTING_PATH,
                "{\"status\":\"RESOLVED\",\"revision\":0}", "application/json", token()).statusCode());
        accounts.permissions(student.id(), new AccountRequests.Permissions("STUDENT", false, false), admin.id());
        assertEquals(401, call(browser, "GET", "/api/auth/me", "", null, null).statusCode());

        // Competing changes cannot remove or bypass the owner.
        var second = accounts.create(new AccountRequests.Create("second.admin", "Synthetic administrator",
                temporary, "ADMIN"), admin.id());
        try (var executor = Executors.newFixedThreadPool(2)) {
            var outcomes = executor.invokeAll(List.<java.util.concurrent.Callable<Boolean>>of(
                    () -> disable(admin.id(), second.id()), () -> disable(second.id(), admin.id())));
            assertEquals(1, outcomes.stream().filter(result -> {
                try { return result.get(); } catch (Exception exception) { throw new RuntimeException(exception); }
            }).count());
        }
        assertEquals(1L, jdbc.queryForObject(
                "SELECT count(*) FROM portal_account WHERE role = 'ADMIN' AND enabled", Long.class));

        // Logout clears a valid session even while a temporary password is required.
        if (!accounts.get(admin.id()).enabled()) {
            accounts.permissions(admin.id(), new AccountRequests.Permissions("ADMIN", true, false), second.id());
        }
        assertEquals(204, login("first.admin", temporary));
        String csrf = token();
        assertEquals(204, call(browser, "POST", "/api/auth/logout", "", null, csrf).statusCode());
        assertEquals(401, call(browser, "GET", "/api/auth/me", "", null, null).statusCode());

        registrationAndRecovery();
    }

    private boolean disable(UUID target, UUID actor) {
        try {
            accounts.permissions(target, new AccountRequests.Permissions("ADMIN", false, false), actor);
            return true;
        } catch (ResponseStatusException exception) {
            assertEquals(403, exception.getStatusCode().value());
            return false;
        }
    }

    private void collegeAndPublication(UUID admin, UUID student) throws Exception {
        college.save("programs", java.util.Map.of("code", "btech", "name", "Synthetic BTech",
                "department_code", "cse", "active", true), admin);
        college.save("cohorts", java.util.Map.of("code", "2026", "name", "Synthetic cohort",
                "program_code", "btech", "active", true), admin);
        college.save("students", java.util.Map.of("code", "s1", "name", "Synthetic student",
                "account_id", student.toString(), "cohort_code", "2026", "active", true), admin);
        assertEquals(1, college.student(student).size());
        assertTrue(college.student(admin).isEmpty());
        String facultyTemporary = UUID.randomUUID().toString();
        String facultyPassword = UUID.randomUUID().toString();
        var teacher = accounts.create(new AccountRequests.Create("faculty.one", "Synthetic faculty",
                facultyTemporary, "FACULTY"), admin);
        accounts.changePassword(teacher.id(), 0, facultyTemporary, facultyPassword);
        var facultyBrowser = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        assertEquals(204, call(facultyBrowser, "POST", "/api/auth/login",
                "username=faculty.one&password=" + facultyPassword + "&portalRole=FACULTY",
                "application/x-www-form-urlencoded", token(facultyBrowser)).statusCode());
        AdmissionEnquiryHttpChecks.verify(this::call, browser, token(), facultyBrowser, token(facultyBrowser), jdbc, admin, mail);
        college.save("faculty", java.util.Map.of("code", "f1", "name", "Synthetic faculty",
                "account_id", teacher.id().toString(), "department_code", "cse", "active", true), admin);
        college.save("courses", java.util.Map.of("code", "cs101", "name", "Synthetic computing",
                "department_code", "cse", "active", true), admin);
        college.save("terms", java.util.Map.of("code", "t1", "name", "Synthetic term",
                "starts_on", "2026-01-01", "ends_on", "2026-06-01", "active", true), admin);
        college.save("offerings", java.util.Map.of("code", "o1", "name", "Synthetic offering",
                "course_code", "cs101", "cohort_code", "2026", "term_code", "t1", "active", true), admin);
        var assignment = new java.util.HashMap<String, Object>(java.util.Map.of("code", "a1",
                "name", "Synthetic assignment", "faculty_code", "f1", "offering_code", "o1", "active", true));
        college.save("assignments", assignment, admin);
        assertEquals(1, college.faculty(teacher.id()).size());
        assertTrue(college.faculty(student).isEmpty());
        academicScheduling(student, teacher.id());
        AttendanceReviewHttpChecks.verify(this::call, browser, token(), facultyBrowser, token(facultyBrowser), jdbc, student, teacher.id());
        examPublication(student, teacher.id());
        assignment.put("active", false);
        college.save("assignments", assignment, admin);
        assertTrue(college.faculty(teacher.id()).isEmpty());
        UUID notice = UUID.randomUUID();
        var now = java.time.OffsetDateTime.now();
        notices.save(notice, new edu.vishvaya.portal.api.NoticeRequest("DEMO", "Synthetic notice",
                "Synthetic summary", 100, true, now.minusMinutes(1), now.plusMinutes(1)), admin);
        assertTrue(call(browser, "GET", "/api/public/announcements", "", null, null).body().contains(notice.toString()));
        notices.save(notice, new edu.vishvaya.portal.api.NoticeRequest("DEMO", "Scheduled notice",
                "Synthetic summary", 100, true, now.plusDays(1), null), admin);
        assertFalse(call(browser, "GET", "/api/public/announcements", "", null, null).body().contains(notice.toString()));
        notices.save(notice, new edu.vishvaya.portal.api.NoticeRequest("DEMO", "Expired notice",
                "Synthetic summary", 100, true, now.minusDays(2), now.minusDays(1)), admin);
        assertFalse(call(browser, "GET", "/api/public/announcements", "", null, null).body().contains(notice.toString()));
        notices.save(notice, new edu.vishvaya.portal.api.NoticeRequest("DEMO", "Synthetic notice",
                "Synthetic summary", 100, false, now.minusMinutes(1), null), admin);
        assertFalse(call(browser, "GET", "/api/public/announcements", "", null, null).body().contains(notice.toString()));
        assertEquals(200, call(browser, "GET", "/api/admin/setup/programs", "", null, null).statusCode());
        UUID internal = UUID.randomUUID();
        var target = new edu.vishvaya.portal.api.PortalNoticeRequest("Synthetic semester form",
                "Synthetic notice for cohort 2026", "STUDENT", "2026", student,
                true, now.minusMinutes(1), now.plusDays(1));
        portalNotices.save(internal, target, admin);
        byte[] pdf="%PDF-1.4\nSynthetic test document".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        var attachment = new org.springframework.mock.web.MockMultipartFile("file","official.pdf","application/pdf",pdf);
        documents.upload(internal, attachment, admin);
        String privatePdf = "/api/portal/notices/" + internal + "/attachment";
        assertEquals(404, call(facultyBrowser, "GET", privatePdf, "", null, null).statusCode());
        assertEquals(200, call(browser, "GET", privatePdf, "", null, null).statusCode());
        assertTrue(portalNotices.inbox(student).stream().anyMatch(row -> row.get("id").equals(internal)));
        assertFalse(call(facultyBrowser, "GET", "/api/portal/notices", "", null, null)
                .body().contains(internal.toString()));
        assertFalse(portalNotices.inbox(admin).isEmpty());
        assertFalse(call(browser, "GET", "/api/public/announcements", "", null, null).body().contains(internal.toString()));
        accounts.permissions(teacher.id(), new AccountRequests.Permissions("FACULTY", true, true), admin);
        assertEquals(401, call(facultyBrowser, "GET", "/api/auth/me", "", null, null).statusCode());
        assertEquals(204, call(facultyBrowser, "POST", "/api/auth/login",
                "username=faculty.one&password=" + facultyPassword + "&portalRole=FACULTY",
                "application/x-www-form-urlencoded", token(facultyBrowser)).statusCode());
        assertThrows(ResponseStatusException.class, () -> portalNotices.save(internal, target, teacher.id()));
        portalNotices.save(internal, new edu.vishvaya.portal.api.PortalNoticeRequest("Unpublished",
                "Synthetic withdrawn notice", "STUDENT", "2026", student,
                false, now.minusMinutes(1), null), admin);
        assertTrue(portalNotices.inbox(student).isEmpty());
        assignment.put("active", true);
        college.save("assignments", assignment, admin);
        UUID facultyNotice = UUID.randomUUID();
        var cohortNotice = new edu.vishvaya.portal.api.PortalNoticeRequest("Synthetic faculty notice",
                "Students in the assigned cohort only", "STUDENT", "2026", null,
                true, now.minusMinutes(1), now.plusDays(1));
        PortalNoticeAttachmentHttpChecks.submit(this::call, browser, token(), facultyBrowser, token(facultyBrowser),
                facultyNotice, new String(pdf, java.nio.charset.StandardCharsets.US_ASCII), now.minusMinutes(1));
        assertFalse(portalNotices.inbox(student).stream().anyMatch(row -> row.get("id").equals(facultyNotice)));
        long revision=((Number)portalNotices.managed(admin).stream().filter(row->row.get("id").equals(facultyNotice))
                .findFirst().orElseThrow().get("revision")).longValue();
        documents.approve(facultyNotice,revision,true,admin);
        assertArrayEquals(pdf,documents.download(facultyNotice,student).bytes());
        String cohortPdf = "/api/portal/notices/" + facultyNotice + "/attachment";
        assertEquals(200, call(facultyBrowser, "GET", cohortPdf, "", null, null).statusCode());
        assertThrows(ResponseStatusException.class,()->documents.approve(facultyNotice,revision,true,admin));
        assertTrue(portalNotices.inbox(student).stream().anyMatch(row -> row.get("id").equals(facultyNotice)));
        assignment.put("active", false);
        college.save("assignments", assignment, admin);
        assertFalse(call(facultyBrowser, "GET", "/api/portal/notices", "", null, null)
                .body().contains(facultyNotice.toString()));
        assertEquals(404, call(facultyBrowser, "GET", cohortPdf, "", null, null).statusCode());
        assertThrows(ResponseStatusException.class, () -> documents.upload(facultyNotice, attachment, teacher.id()));
        assertThrows(ResponseStatusException.class, () -> portalNotices.save(facultyNotice, cohortNotice, teacher.id()));
        recurringSchedule(admin,teacher.id(),facultyBrowser);
        for (String audience : List.of("STUDENT", "ADMIN")) {
            String title = audience.equals("STUDENT") ? "Synthetic holiday" : "Private administrator date";
            portalNotices.save(UUID.randomUUID(), new edu.vishvaya.portal.api.PortalNoticeRequest(title,
                    "Synthetic calendar event", audience, null, audience.equals("STUDENT") ? student : null,
                    true, java.time.OffsetDateTime.now().minusMinutes(1), null,
                    "HOLIDAY", java.time.LocalDate.of(2026,2,10), false), admin);
        }
    }

    private void academicScheduling(UUID student, UUID teacher) throws Exception {
        String csrf = token();
        String academic = "/api/admin/academic";
        String dates = """
                {"startsOn":"2026-01-01","endsOn":"2026-06-01"}
                """;
        assertTrue(call(browser, "GET", "/api/admin/setup/terms", "", null, null)
                .body().contains("\"starts_on\":\"2026-01-01\""));
        assertEquals(204, call(browser, "PUT", academic + "/enrollments/o1/" + student,
                dates, "application/json", csrf).statusCode());
        String lesson = """
                {"offeringCode":"o1","instructorId":"%s","room":"Lab A",
                    "startsAt":"2026-02-02T10:00:00+05:30","endsAt":"2026-02-02T11:00:00+05:30"}
                """.formatted(teacher);
        try (var executor = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> schedule = () -> call(browser, "PUT",
                    academic + "/sessions/" + UUID.randomUUID(), lesson, "application/json", csrf).statusCode();
            var outcomes = executor.invokeAll(List.of(schedule, schedule));
            assertEquals(List.of(204, 409), java.util.stream.Stream.of(outcomes.get(0).get(), outcomes.get(1).get())
                    .sorted().toList());
        }
        assertEquals(204, call(browser, "PUT", academic + "/sessions/" + UUID.randomUUID(),
                lesson.replace("T10:00:00","T16:00:00").replace("T11:00:00","T17:00:00"),
                "application/json", csrf).statusCode());
        var timetable = call(browser, "GET", academic + "/timetable?week=2026-02-02", "", null, null);
        assertEquals(200, timetable.statusCode());
        assertTrue(timetable.body().contains("Lab A"));
    }

    private void examPublication(UUID student, UUID teacher) throws Exception {
        UUID id = UUID.randomUUID();
        String exam = "/api/admin/exams/" + id;
        String csrf = token();
        String schedule = """
                {"offeringCode":"o1","title":"Synthetic exam","kind":"REGULAR","room":"Lab A",
                    "startsAt":"2026-02-02T10:00:00+05:30","endsAt":"2026-02-02T11:00:00+05:30",
                    "maxScore":100,"passScore":40,"state":"SCHEDULED"}
                """;
        assertEquals(204, call(browser, "PUT", exam, schedule, "application/json", csrf).statusCode());
        assertEquals(409, call(browser, "POST", exam + "/release", "{\"revision\":0}",
                "application/json", csrf).statusCode());
        String score = "{\"examRevision\":0,\"score\":75.25}";
        assertEquals(404, call(browser, "PUT", exam + "/scores/" + teacher, score,
                "application/json", csrf).statusCode());
        assertEquals(204, call(browser, "PUT", exam + "/scores/" + student, score,
                "application/json", csrf).statusCode());
        assertEquals(409, call(browser, "POST", exam + "/release", "{\"revision\":0}",
                "application/json", csrf).statusCode());
        assertEquals(204, call(browser, "POST", exam + "/release", "{\"revision\":1}",
                "application/json", csrf).statusCode());
        assertEquals(204, call(browser, "POST", exam + "/release", "{\"revision\":1}",
                "application/json", csrf).statusCode());
        UUID original=UUID.randomUUID();
        String midterm="/api/admin/exams/"+original;
        String missed=schedule.replace("Synthetic exam","Missed midterm")
                .replace("T10:00:00","T12:00:00").replace("T11:00:00","T13:00:00")
                .replace("\"state\":\"SCHEDULED\"","\"state\":\"SCHEDULED\",\"assessment\":\"MIDTERM_2\"");
        assertEquals(204,call(browser,"PUT",midterm,missed,"application/json",csrf).statusCode());
        assertEquals(204,call(browser,"PUT",midterm+"/scores/"+student,"{\"examRevision\":0,\"absent\":true}",
                "application/json",csrf).statusCode());
        assertEquals(204,call(browser,"POST",midterm+"/release","{\"revision\":1}",
                "application/json",csrf).statusCode());
        String makeup="/api/admin/exams/"+UUID.randomUUID();
        String replacement=missed.replace("Missed midterm","Synthetic re-midterm")
                .replace("2026-02-02","2026-02-05").replace("\"MIDTERM_2\"",
                    "\"RE_MIDTERM\",\"makeupExamFor\":\""+original+"\"");
        assertEquals(204,call(browser,"PUT",makeup,replacement,"application/json",csrf).statusCode());
        assertTrue(call(browser,"GET",makeup+"/roster","",null,null).body().contains(student.toString()));
    }

    private void recurringSchedule(UUID admin,UUID teacher,HttpClient facultyBrowser) throws Exception {
        var today=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        college.save("terms",java.util.Map.of("code","t2","name","Future demo term","semester_number",2,
                "starts_on",today.plusDays(1).toString(),"ends_on",today.plusDays(35).toString(),"active",true),admin);
        college.save("offerings",java.util.Map.of("code","o2","name","Future computing","course_code","cs101",
                "cohort_code","2026","term_code","t2","active",true),admin);
        String facultyRequests = "/api/faculty/teaching-requests";
        String adminRequests = "/api/admin/teaching-requests";
        String submission = "{\"offeringCode\":\"o2\"}";
        String facultyCsrf = token(facultyBrowser), csrf = token();
        assertEquals(403,call(facultyBrowser,"GET",adminRequests,"",null,null).statusCode());
        assertEquals(403,call(browser,"GET",facultyRequests,"",null,null).statusCode());
        assertTrue(call(facultyBrowser,"GET",facultyRequests+"/choices","",null,null).body().contains("\"o2\""));
        assertEquals(403,call(facultyBrowser,"POST",facultyRequests,submission,"application/json",null).statusCode());
        assertEquals(201,call(facultyBrowser,"POST",facultyRequests,submission,"application/json",facultyCsrf).statusCode());
        assertEquals(409,call(facultyBrowser,"POST",facultyRequests,submission,"application/json",facultyCsrf).statusCode());
        UUID review = jdbc.queryForObject("SELECT id FROM teaching_request WHERE faculty_id=? AND status='PENDING'",
                UUID.class,teacher);
        assertTrue(call(browser,"GET",adminRequests,"",null,null).body().contains(review.toString()));
        assertTrue(college.faculty(teacher).isEmpty());
        assertEquals(204,call(browser,"PUT",adminRequests+"/"+review,"{\"approve\":false}","application/json",csrf).statusCode());
        assertTrue(call(facultyBrowser,"GET",facultyRequests,"",null,null).body().contains("DECLINED"));
        assertEquals(201,call(facultyBrowser,"POST",facultyRequests,submission,"application/json",facultyCsrf).statusCode());
        UUID approval = jdbc.queryForObject("SELECT id FROM teaching_request WHERE faculty_id=? AND status='PENDING'",
                UUID.class,teacher);
        assertEquals(204,call(browser,"PUT",adminRequests+"/"+approval,"{\"approve\":true}","application/json",csrf).statusCode());
        assertEquals(409,call(browser,"PUT",adminRequests+"/"+approval,"{\"approve\":false}","application/json",csrf).statusCode());
        assertTrue(call(facultyBrowser,"GET","/api/faculty/dashboard","",null,null).body().contains("\"o2\""));
        UUID slot=UUID.randomUUID();
        String path="/api/admin/academic/weekly-slots/";
        String body="""
                {"offeringCode":"o2","instructorId":"%s","weekday":1,"startTime":"09:00",
                    "endTime":"10:00","room":"Synthetic weekly room","active":true}
                """.formatted(teacher);
        assertEquals(204,call(browser,"PUT",path+slot,body,"application/json",csrf).statusCode());
        assertEquals(409,call(browser,"PUT",path+UUID.randomUUID(),body,"application/json",csrf).statusCode());
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM academic_session WHERE weekly_slot_id=?",Long.class,slot)>1);
    }

    private void registrationAndRecovery() throws Exception {
        registration.register(new edu.vishvaya.portal.api.RegistrationRequest("demo.user","Demo visitor",
                "9876543210","demo@example.test","STUDENT","unused"));
        UUID registeredId=jdbc.queryForObject("SELECT id FROM portal_account WHERE login='demo.user'",UUID.class);
        assertEquals("demo@example.test",registration.profile(registeredId).get("email"));
        assertThrows(ResponseStatusException.class,()->registration.register(
                new edu.vishvaya.portal.api.RegistrationRequest("different.user","  DEMO   visitor ",
                "9876543210","other@example.test","FACULTY","unused")));
        var message=org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mail).send(org.mockito.ArgumentMatchers.eq("demo@example.test"),
                org.mockito.ArgumentMatchers.eq("Vishvaya demo registration"),message.capture());
        String temporary=message.getValue().split("Temporary password: ")[1].split("\\s")[0];
        assertEquals(401,call(browser,"POST","/api/auth/login",
                "username=demo.user&password="+temporary+"&portalRole=FACULTY",
                "application/x-www-form-urlencoded",token()).statusCode());
        assertEquals(204,call(browser,"POST","/api/auth/login",
                "username=demo%40example.test&password="+temporary+"&portalRole=STUDENT",
                "application/x-www-form-urlencoded",token()).statusCode());
        registration.recover("demo.user","STUDENT");
        var codeMessage=org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mail).send(org.mockito.ArgumentMatchers.eq("demo@example.test"),
                org.mockito.ArgumentMatchers.eq("Vishvaya password reset code"),codeMessage.capture());
        String code=codeMessage.getValue().split("code is ")[1].substring(0,6);
        assertFalse(registration.reset("demo.user","STUDENT",code.equals("000000")?"111111":"000000",temporary+"X"));
        assertTrue(registration.reset("demo.user","STUDENT",code,temporary+"X"));
        assertFalse(registration.reset("demo.user","STUDENT",code,temporary+"Y"));
        assertEquals(401,call(browser,"GET","/api/auth/me","",null,null).statusCode());
        assertEquals(204,call(browser,"POST","/api/auth/login",
                "username=demo.user&password="+temporary+"X&portalRole=STUDENT",
                "application/x-www-form-urlencoded",token()).statusCode());
        var me=call(browser,"GET","/api/auth/me","",null,null);
        assertTrue(me.body().contains("\"passwordChangeRequired\":false"));
    }

    private void staffApproval() throws Exception {
        registration.register(new edu.vishvaya.portal.api.RegistrationRequest("pending.faculty","Synthetic faculty",
                "9876543218","faculty@example.test","FACULTY","unused"));
        registration.register(new edu.vishvaya.portal.api.RegistrationRequest("pending.admin","Synthetic administrator",
                "9876543219","admin@example.test","ADMIN","unused"));
        assertEquals(0L,jdbc.queryForObject("SELECT count(*) FROM portal_account WHERE login LIKE 'pending.%'",Long.class));
        org.mockito.Mockito.verify(mail).send(org.mockito.ArgumentMatchers.eq("faculty@example.test"),
                org.mockito.ArgumentMatchers.eq("Vishvaya access request received"),org.mockito.ArgumentMatchers.anyString());
        UUID faculty=jdbc.queryForObject("SELECT id FROM staff_access_request WHERE login='pending.faculty'",UUID.class);
        UUID administrator=jdbc.queryForObject("SELECT id FROM staff_access_request WHERE login='pending.admin'",UUID.class);
        assertEquals(200,call(browser,"GET","/api/admin/staff-access","",null,null).statusCode());
        assertEquals(204,call(browser,"POST","/api/admin/staff-access/"+faculty+"/decision",
                "{\"approved\":true}","application/json",token()).statusCode());
        assertEquals("FACULTY",jdbc.queryForObject("SELECT role FROM portal_account WHERE login='pending.faculty'",String.class));
        assertTrue(jdbc.queryForObject(
                "SELECT password_change_required FROM portal_account WHERE login='pending.faculty'",Boolean.class));
        org.mockito.Mockito.verify(mail).send(org.mockito.ArgumentMatchers.eq("faculty@example.test"),
                org.mockito.ArgumentMatchers.eq("Vishvaya access request approved"),org.mockito.ArgumentMatchers.anyString());
        assertEquals(204,call(browser,"POST","/api/admin/staff-access/"+administrator+"/decision",
                "{\"approved\":false,\"message\":\"Please apply for faculty access.\"}",
                "application/json",token()).statusCode());
        assertEquals("DECLINED",jdbc.queryForObject("SELECT state FROM staff_access_request WHERE id=?",String.class,administrator));
        assertEquals(0L,jdbc.queryForObject("SELECT count(*) FROM portal_account WHERE login='pending.admin'",Long.class));
    }
}
