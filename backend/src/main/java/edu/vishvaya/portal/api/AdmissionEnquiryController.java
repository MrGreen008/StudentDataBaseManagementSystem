package edu.vishvaya.portal.api;

import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.EnquiryService;
import edu.vishvaya.portal.service.EnquiryService.ReviewStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/staff/admission-enquiries")
public class AdmissionEnquiryController {
    public record StatusUpdate(@NotNull ReviewStatus status, @NotNull @PositiveOrZero Long revision) {}

    private final EnquiryService enquiries;

    public AdmissionEnquiryController(EnquiryService enquiries) {
        this.enquiries = enquiries;
    }

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(enquiries.list());
    }

    @PutMapping("/{reference}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable @Pattern(regexp = "[0-9A-F]{16}") String reference,
                       @Valid @RequestBody StatusUpdate input, @AuthenticationPrincipal AccountPrincipal actor) {
        enquiries.updateStatus(reference, input.status(), input.revision(), actor);
    }
}
