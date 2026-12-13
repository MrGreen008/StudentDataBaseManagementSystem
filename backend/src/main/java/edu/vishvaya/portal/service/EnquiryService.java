package edu.vishvaya.portal.service;

import edu.vishvaya.portal.api.EnquiryReceipt;
import edu.vishvaya.portal.api.EnquiryRequest;
import edu.vishvaya.portal.security.AccountPrincipal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

public interface EnquiryService {

    EnquiryReceipt submit(EnquiryRequest request);
    List<Map<String, Object>> list();
    void updateStatus(String reference, ReviewStatus status, long revision, AccountPrincipal actor);
    List<Map<String, Object>> replies(String reference);
    void reply(String reference, UUID id, String message, MultipartFile file, AccountPrincipal actor);

    enum ReviewStatus { IN_REVIEW, RESOLVED }
}
