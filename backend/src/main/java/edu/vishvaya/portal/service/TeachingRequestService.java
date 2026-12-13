package edu.vishvaya.portal.service;

import edu.vishvaya.portal.persistence.AccountRepository;
import edu.vishvaya.portal.persistence.TeachingRequestRepository;
import edu.vishvaya.portal.security.AccountPrincipal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TeachingRequestService {
    private final TeachingRequestRepository requests;
    private final AccountRepository accounts;

    public TeachingRequestService(TeachingRequestRepository requests, AccountRepository accounts) {
        this.requests = requests;
        this.accounts = accounts;
    }

    public List<Map<String, Object>> choices(UUID faculty) {
        return requests.choices(faculty);
    }

    public List<Map<String, Object>> list(UUID faculty) {
        return requests.requests(faculty);
    }

    @Transactional
    public void submit(AccountPrincipal actor, String offering) {
        lockActor(actor, "FACULTY");
        UUID faculty = actor.id();
        if (requests.lockFaculty(faculty) == null || requests.lockEligibleOffering(offering) == null) {
            throw conflict("This offering is unavailable for requests.");
        }
        if (requests.assigned(faculty, offering) || !requests.submit(faculty, offering)) {
            throw conflict("You already have an assignment or pending request for this offering.");
        }
    }

    @Transactional
    public void decide(UUID id, boolean approve, AccountPrincipal actor) {
        lockActor(actor, "ADMIN");
        String admin = actor.id().toString();
        var request = requests.lockRequest(id);
        if (request.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Teaching request not found.");
        }
        if (!"PENDING".equals(request.get("status"))) {
            throw conflict("This request has already been reviewed.");
        }
        if (approve) {
            UUID faculty = (UUID) request.get("faculty_id");
            String offering = (String) request.get("offering_code");
            String name = requests.lockFaculty(faculty);
            String department = requests.lockEligibleOffering(offering);
            if (name == null || department == null) {
                throw conflict("The faculty account or offering is no longer eligible.");
            }
            String profile = requests.profile(faculty, name, department, admin);
            if (profile == null) {
                throw conflict("Activate the faculty profile in College setup before approving.");
            }
            requests.assign(profile, offering, name, admin);
        }
        requests.decide(id, approve, admin);
    }

    private void lockActor(AccountPrincipal actor, String role) {
        accounts.lockIdentity();
        if (accounts.byId(actor.id()).filter(account -> account.enabled() && !account.passwordChangeRequired()
                && account.securityVersion() == actor.version() && account.role().equals(role)).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This session is no longer authorized.");
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
