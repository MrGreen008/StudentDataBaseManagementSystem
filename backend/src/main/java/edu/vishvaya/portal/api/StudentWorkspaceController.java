package edu.vishvaya.portal.api;

import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.StudentWorkspace;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/student")
public class StudentWorkspaceController {
    private final StudentWorkspace workspace;

    public StudentWorkspaceController(StudentWorkspace workspace) {
        this.workspace = workspace;
    }

    public record Bio(@NotNull @Size(max = 700) String bio) {}

    @GetMapping("/workspace-profile")
    public Map<String, Object> profile(@AuthenticationPrincipal AccountPrincipal principal) {
        return workspace.profile(principal.id());
    }

    @GetMapping("/curriculum")
    public List<Map<String, Object>> curriculum(@AuthenticationPrincipal AccountPrincipal principal) {
        return workspace.curriculum(principal.id());
    }

    @GetMapping("/calendar")
    public Map<String, List<Map<String, Object>>> calendar(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month,
            @AuthenticationPrincipal AccountPrincipal principal) {
        return workspace.calendar(principal.id(), month);
    }

    @PutMapping("/workspace-profile/bio")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void bio(@Valid @RequestBody Bio input, @AuthenticationPrincipal AccountPrincipal principal) {
        workspace.saveBio(principal.id(), input.bio());
    }

    @GetMapping("/workspace-profile/photo")
    public ResponseEntity<byte[]> photo(@AuthenticationPrincipal AccountPrincipal principal) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff").body(workspace.photo(principal.id()));
    }

    @PostMapping("/workspace-profile/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void photo(@RequestParam MultipartFile file, @AuthenticationPrincipal AccountPrincipal principal) throws IOException {
        if (file.getSize() > 2 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Choose a profile photo up to 2 MB.");
        }
        workspace.savePhoto(principal.id(), file.getBytes());
    }

    @DeleteMapping("/workspace-profile/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removePhoto(@AuthenticationPrincipal AccountPrincipal principal) {
        workspace.removePhoto(principal.id());
    }
}
