package edu.vishvaya.portal.api;

import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.PortalNoticeService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

@RestController
public class PortalNoticeController {
    private final PortalNoticeService notices;
    public PortalNoticeController(PortalNoticeService notices) { this.notices=notices; }
    @GetMapping("/api/portal/notices")
    public List<Map<String,Object>> inbox(@AuthenticationPrincipal AccountPrincipal principal) {
        return notices.inbox(principal.id());
    }
    @GetMapping("/api/portal/academic-bulletins")
    public List<Map<String,Object>> academicBulletins(@AuthenticationPrincipal AccountPrincipal principal) {
        return notices.academicBulletins(principal.id());
    }
    @GetMapping("/api/staff/portal-notices")
    public List<Map<String,Object>> managed(@AuthenticationPrincipal AccountPrincipal principal) {
        return notices.managed(principal.id());
    }
    @PutMapping(value="/api/staff/portal-notices/{id}", consumes=MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@PathVariable UUID id, @Valid @RequestBody PortalNoticeRequest request,
                     @AuthenticationPrincipal AccountPrincipal principal) {
        notices.save(id,request,principal.id());
    }

    @PutMapping(value="/api/staff/portal-notices/{id}", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveWithAttachment(@PathVariable UUID id, @Valid @RequestPart("notice") PortalNoticeRequest request,
                                   @RequestPart("file") MultipartFile file,
                                   @AuthenticationPrincipal AccountPrincipal principal) {
        notices.saveWithAttachment(id,request,file,principal.id());
    }
}
