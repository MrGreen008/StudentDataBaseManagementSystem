package edu.vishvaya.portal.service.impl;

import edu.vishvaya.portal.api.EnquiryReceipt;
import edu.vishvaya.portal.api.EnquiryRequest;
import edu.vishvaya.portal.persistence.AccountRepository;
import edu.vishvaya.portal.persistence.EnquiryRepository;
import edu.vishvaya.portal.persistence.SavedEnquiry;
import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.EnquiryService;
import edu.vishvaya.portal.service.EnquiryTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;

@Service
public class EnquiryServiceImpl implements EnquiryService {

    private static final Logger log = LoggerFactory.getLogger(EnquiryServiceImpl.class);

    private final EnquiryRepository repository;
    private final AccountRepository accounts;

    public EnquiryServiceImpl(EnquiryRepository repository, AccountRepository accounts) {
        this.repository = repository;
        this.accounts = accounts;
    }

    @Override
    public List<Map<String, Object>> list() {
        return repository.list();
    }

    @Override
    @Transactional
    public void updateStatus(String reference, ReviewStatus status, long revision, AccountPrincipal actor) {
        accounts.lockIdentity();
        if (accounts.byId(actor.id()).filter(account -> account.enabled() && !account.passwordChangeRequired()
                && account.securityVersion() == actor.version()
                && ("ADMIN".equals(account.role()) || "FACULTY".equals(account.role()))).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This session is no longer authorized.");
        }
        if (repository.updateStatus(reference, status.name(), revision, actor.id().toString())) return;
        if (!repository.exists(reference)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Admission enquiry not found.");
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "This enquiry has changed. Refresh and try again.");
    }

    @Override
    @Transactional
    public EnquiryReceipt submit(EnquiryRequest request) {
        SavedEnquiry savedEnquiry = repository.save(request);
        EnquiryReceipt receipt = new EnquiryReceipt(
                savedEnquiry.reference(),
                savedEnquiry.createdAt(),
                EnquiryTimeFormatter.formatForDisplay(savedEnquiry.createdAt()),
                "Your enquiry has been received."
        );
        log.info("Admission enquiry saved with reference {}", receipt.reference());
        return receipt;
    }
}
