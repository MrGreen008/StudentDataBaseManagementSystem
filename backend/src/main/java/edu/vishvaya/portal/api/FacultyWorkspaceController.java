package edu.vishvaya.portal.api;

import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.FacultyWorkspaceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class FacultyWorkspaceController {
    public record Profile(@NotNull @Size(max=2000) String bio,@NotNull @Size(max=1000) String interests,
                          @NotNull @Size(max=4000) String publications,@NotNull @Size(max=4000) String research,
                          @NotNull @Size(max=4000) String patents) {}
    public record Duty(@NotNull Boolean active) {}
    private final FacultyWorkspaceService workspace;

    public FacultyWorkspaceController(FacultyWorkspaceService workspace) {
        this.workspace=workspace;
    }

    @GetMapping("/api/faculty/workspace-profile")
    public Map<String,Object> profile(@AuthenticationPrincipal AccountPrincipal actor) {
        return workspace.profile(actor.id());
    }

    @PutMapping("/api/faculty/workspace-profile")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@Valid @RequestBody Profile input,@AuthenticationPrincipal AccountPrincipal actor) {
        workspace.saveProfile(actor,input.bio(),input.interests(),input.publications(),input.research(),input.patents());
    }

    @GetMapping("/api/faculty/workspace-profile/photo")
    public ResponseEntity<byte[]> photo(@AuthenticationPrincipal AccountPrincipal actor) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options","nosniff").body(workspace.photo(actor.id()));
    }

    @PostMapping("/api/faculty/workspace-profile/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void photo(@RequestParam MultipartFile file,@AuthenticationPrincipal AccountPrincipal actor) throws IOException {
        if (file.getSize()>2*1024*1024) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Choose a profile photo up to 2 MB.");
        }
        workspace.savePhoto(actor,file.getBytes());
    }

    @DeleteMapping("/api/faculty/workspace-profile/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removePhoto(@AuthenticationPrincipal AccountPrincipal actor) {
        workspace.savePhoto(actor,null);
    }

    @GetMapping("/api/faculty/academic/attendance-calendar")
    public Map<String,List<Map<String,Object>>> calendar(@RequestParam String offering,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate month,
            @AuthenticationPrincipal AccountPrincipal actor) {
        return workspace.calendar(actor.id(),offering,month);
    }

    @GetMapping("/api/faculty/exam-duties")
    public List<Map<String,Object>> duties(@AuthenticationPrincipal AccountPrincipal actor) {
        return workspace.duties(actor.id());
    }

    @GetMapping("/api/admin/exams/{exam}/invigilators")
    public List<Map<String,Object>> invigilators(@PathVariable UUID exam) {
        return workspace.invigilators(exam);
    }

    @PutMapping("/api/admin/exams/{exam}/invigilators/{faculty}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(@PathVariable UUID exam,@PathVariable UUID faculty,@Valid @RequestBody Duty input,
                       @AuthenticationPrincipal AccountPrincipal actor) {
        workspace.assignDuty(exam,faculty,input.active(),actor);
    }
}
