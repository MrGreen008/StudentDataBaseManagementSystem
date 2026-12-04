package edu.vishvaya.portal.api;

import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.StaffAccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/staff-access")
public class StaffAccessController {
    public record Decision(@NotNull Boolean approved,@Size(max=1000) String message) {}

    private final StaffAccessService requests;

    public StaffAccessController(StaffAccessService requests) {
        this.requests=requests;
    }

    @GetMapping
    public List<Map<String,Object>> list(@AuthenticationPrincipal AccountPrincipal principal) {
        return requests.list(principal.id());
    }

    @PostMapping("/{id}/decision")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@PathVariable UUID id,@Valid @RequestBody Decision input,
                       @AuthenticationPrincipal AccountPrincipal principal) {
        requests.decide(id,input.approved(),input.message(),principal.id());
    }
}
