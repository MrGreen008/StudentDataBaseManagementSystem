package edu.vishvaya.portal.api;

import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.StaffPresenceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class StaffPresenceController {
    public record CheckIn(@NotNull LocalTime availableUntil) {}
    public record Request(@NotNull StaffPresenceService.Punch punch,@NotNull OffsetDateTime occurredAt,
                          LocalTime availableUntil,@Size(max=500) String reason) {}
    public record Review(@NotNull Boolean approved,@Size(max=500) String note) {}
    public record DeviceEvent(@NotNull UUID eventId,@NotNull UUID staffId,@NotNull StaffPresenceService.Punch punch,
                              @NotNull OffsetDateTime occurredAt,LocalTime availableUntil) {}

    private final StaffPresenceService presence;
    private final byte[] deviceToken;

    public StaffPresenceController(StaffPresenceService presence,@Value("${PORTAL_DEVICE_TOKEN:}") String deviceToken) {
        this.presence=presence;
        this.deviceToken=deviceToken.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping({"/api/admin/availability","/api/faculty/availability","/api/student/availability"})
    public List<Map<String,Object>> directory(@AuthenticationPrincipal AccountPrincipal principal) {
        return presence.directory(principal);
    }

    @GetMapping({"/api/admin/availability/history","/api/faculty/availability/history"})
    public List<Map<String,Object>> history(@AuthenticationPrincipal AccountPrincipal principal) {
        return presence.history(principal.id());
    }

    @GetMapping("/api/admin/availability/history/{staff}")
    public List<Map<String,Object>> staffHistory(@PathVariable UUID staff) {
        return presence.history(staff);
    }

    @PostMapping({"/api/admin/availability/check-in","/api/faculty/availability/check-in"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void checkIn(@Valid @RequestBody CheckIn input,@AuthenticationPrincipal AccountPrincipal principal) {
        presence.checkIn(principal,input.availableUntil());
    }

    @PostMapping({"/api/admin/availability/check-out","/api/faculty/availability/check-out"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void checkOut(@AuthenticationPrincipal AccountPrincipal principal) {
        presence.checkOut(principal);
    }

    @GetMapping({"/api/admin/availability/requests","/api/faculty/availability/requests"})
    public List<Map<String,Object>> requests(@AuthenticationPrincipal AccountPrincipal principal) {
        return presence.requests(principal);
    }

    @PostMapping({"/api/admin/availability/requests","/api/faculty/availability/requests"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void request(@Valid @RequestBody Request input,@AuthenticationPrincipal AccountPrincipal principal) {
        presence.request(principal,input.punch(),input.occurredAt(),input.availableUntil(),input.reason());
    }

    @PutMapping("/api/admin/availability/requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void review(@PathVariable UUID id,@Valid @RequestBody Review input,@AuthenticationPrincipal AccountPrincipal principal) {
        presence.review(principal,id,input.approved(),input.note());
    }

    @PostMapping("/api/admin/availability/history/{staff}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void record(@PathVariable UUID staff,@Valid @RequestBody Request input,@AuthenticationPrincipal AccountPrincipal principal) {
        presence.recordStaffAttendance(principal,staff,input.punch(),input.occurredAt(),input.availableUntil(),input.reason());
    }

    @PostMapping("/api/integrations/staff-punches")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ingest(@RequestHeader(value="Authorization",required=false) String authorization,
                       @Valid @RequestBody DeviceEvent input) {
        if (deviceToken.length<32 || authorization==null || !authorization.startsWith("Bearer ")
                || !MessageDigest.isEqual(deviceToken,authorization.substring(7).getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Device bridge authorization required.");
        }
        presence.devicePunch(input.eventId(),input.staffId(),input.punch(),input.occurredAt(),input.availableUntil());
    }
}
