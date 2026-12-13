package edu.vishvaya.portal.api;

import edu.vishvaya.portal.api.AcademicRequests.Mark;
import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.TeachingScheduleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class TeachingScheduleController {
    public record Slot(@NotBlank @Size(max=20) String offeringCode, @NotNull UUID instructorId,
                       @NotNull @Min(1) @Max(5) Integer weekday, @NotNull LocalTime startTime,
                       @NotNull LocalTime endTime, @NotBlank @Size(max=80) String room,
                       boolean active, @PositiveOrZero Long revision) {}

    public record LiveMark(@NotNull Mark mark, @PositiveOrZero Long revision, @Size(max=500) String reason) {}

    public record AttendanceConfirmation(@NotNull @PositiveOrZero Long revision) {}

    private final TeachingScheduleService schedules;

    public TeachingScheduleController(TeachingScheduleService schedules) {
        this.schedules = schedules;
    }

    @GetMapping("/api/admin/academic/weekly-slots")
    public List<Map<String, Object>> slots() {
        return schedules.slots();
    }

    @PutMapping("/api/admin/academic/weekly-slots/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@PathVariable UUID id, @Valid @RequestBody Slot input,
                     @AuthenticationPrincipal AccountPrincipal principal) {
        schedules.save(id,input,principal);
    }

    @GetMapping("/api/student/academic/attendance-summary")
    public List<Map<String, Object>> attendance(@AuthenticationPrincipal AccountPrincipal principal) {
        return schedules.attendanceSummary(principal.id());
    }

    @PutMapping({"/api/admin/academic/sessions/{id}/attendance-confirmation", "/api/faculty/academic/sessions/{id}/attendance-confirmation"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmAttendance(@PathVariable UUID id, @Valid @RequestBody AttendanceConfirmation input,
                                  @AuthenticationPrincipal AccountPrincipal principal) {
        schedules.confirmAttendance(id, input.revision(), principal);
    }

    @PutMapping({"/api/admin/academic/sessions/{id}/marks/{student}", "/api/faculty/academic/sessions/{id}/marks/{student}"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void liveMark(@PathVariable UUID id, @PathVariable UUID student, @Valid @RequestBody LiveMark input,
                         @AuthenticationPrincipal AccountPrincipal principal) {
        schedules.liveMark(id,student,input,principal);
    }

    @GetMapping("/api/admin/academic/attendance-terms")
    public List<Map<String, Object>> attendanceTerms() {
        return schedules.attendanceTerms();
    }

    @PostMapping("/api/admin/academic/attendance-terms/{term}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@PathVariable String term, @AuthenticationPrincipal AccountPrincipal principal) {
        schedules.archive(term,principal);
    }
}
