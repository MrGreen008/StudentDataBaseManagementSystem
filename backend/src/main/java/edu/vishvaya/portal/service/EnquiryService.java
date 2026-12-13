package edu.vishvaya.portal.service;

import edu.vishvaya.portal.api.EnquiryReceipt;
import edu.vishvaya.portal.api.EnquiryRequest;
import edu.vishvaya.portal.security.AccountPrincipal;
import java.util.List;
import java.util.Map;

public interface EnquiryService {

    EnquiryReceipt submit(EnquiryRequest request);
    List<Map<String, Object>> list();
    void updateStatus(String reference, ReviewStatus status, long revision, AccountPrincipal actor);

    enum ReviewStatus { IN_REVIEW, RESOLVED }
}
