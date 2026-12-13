package edu.vishvaya.portal.api;

import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.TeachingRequestService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class TeachingRequestController {
    public record Submission(@NotBlank @Size(max = 20) String offeringCode) {}
    public record Decision(@NotNull Boolean approve) {}

    private final TeachingRequestService requests;

    public TeachingRequestController(TeachingRequestService requests) {
        this.requests = requests;
    }

    @GetMapping("/api/faculty/teaching-requests/choices")
    public List<Map<String, Object>> choices(@AuthenticationPrincipal AccountPrincipal actor) {
        return requests.choices(actor.id());
    }

    @GetMapping("/api/faculty/teaching-requests")
    public List<Map<String, Object>> mine(@AuthenticationPrincipal AccountPrincipal actor) {
        return requests.list(actor.id());
    }

    @PostMapping("/api/faculty/teaching-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public void submit(@Valid @RequestBody Submission submission, @AuthenticationPrincipal AccountPrincipal actor) {
        requests.submit(actor, submission.offeringCode());
    }

    @GetMapping("/api/admin/teaching-requests")
    public List<Map<String, Object>> queue() {
        return requests.list(null);
    }

    @PutMapping("/api/admin/teaching-requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@PathVariable UUID id, @Valid @RequestBody Decision decision,
                       @AuthenticationPrincipal AccountPrincipal actor) {
        requests.decide(id, decision.approve(), actor);
    }
}
