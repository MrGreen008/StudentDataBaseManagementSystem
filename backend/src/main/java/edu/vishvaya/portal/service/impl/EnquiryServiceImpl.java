package edu.vishvaya.portal.service.impl;

import edu.vishvaya.portal.api.EnquiryReceipt;
import edu.vishvaya.portal.api.EnquiryRequest;
import edu.vishvaya.portal.persistence.AccountRepository;
import edu.vishvaya.portal.persistence.EnquiryRepository;
import edu.vishvaya.portal.persistence.SavedEnquiry;
import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.EnquiryService;
import edu.vishvaya.portal.service.EnquiryTimeFormatter;
import edu.vishvaya.portal.service.PortalDocumentService;
import edu.vishvaya.portal.service.PortalMailService;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class EnquiryServiceImpl implements EnquiryService {

    private static final Logger log = LoggerFactory.getLogger(EnquiryServiceImpl.class);

    private final EnquiryRepository repository;
    private final AccountRepository accounts;
    private final PortalMailService mail;
    private final TransactionTemplate transactions;

    public EnquiryServiceImpl(EnquiryRepository repository, AccountRepository accounts,
                              PortalMailService mail, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.accounts = accounts;
        this.mail = mail;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public List<Map<String, Object>> list() {
        return repository.list();
    }

    @Override
    @Transactional
    public void updateStatus(String reference, ReviewStatus status, long revision, AccountPrincipal actor) {
        lockReviewer(actor);
        if (repository.updateStatus(reference, status.name(), revision, actor.id().toString())) return;
        requireEnquiry(reference);
        throw new ResponseStatusException(HttpStatus.CONFLICT, "This enquiry has changed. Refresh and try again.");
    }

    @Override
    public List<Map<String, Object>> replies(String reference) {
        requireEnquiry(reference);
        return repository.replies(reference);
    }

    @Override
    public void reply(String reference, UUID id, String message, MultipartFile file, AccountPrincipal actor) {
        var document = file == null ? null : PortalDocumentService.readPdf(file);
        String body = message.strip();
        String reviewer = actor.id().toString();
        String recipient = transactions.execute(transaction -> {
            lockReviewer(actor);
            String email = repository.recipient(reference);
            if (email == null) throw missingEnquiry();
            if (email.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This enquiry has no email address. Use the phone number to follow up.");
            }
            email = singleRecipient(email);
            mail.requireConfigured();
            if (!repository.startReply(reference, id, body, document == null ? null : document.name(), reviewer)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This reply was already submitted. Check the reply history before sending again.");
            }
            return email;
        });
        String subject = "Vishvaya admission enquiry " + reference;
        if (document == null) mail.send(recipient, subject, body);
        else mail.sendDocument(recipient, subject, body, document);
        transactions.executeWithoutResult(transaction -> repository.markReplySent(id, reviewer));
    }

    private void lockReviewer(AccountPrincipal actor) {
        accounts.lockIdentity();
        if (accounts.byId(actor.id()).filter(account -> account.enabled() && !account.passwordChangeRequired()
                && account.securityVersion() == actor.version()
                && ("ADMIN".equals(account.role()) || "FACULTY".equals(account.role()))).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This session is no longer authorized.");
        }
    }

    private void requireEnquiry(String reference) {
        if (!repository.exists(reference)) throw missingEnquiry();
    }

    private static ResponseStatusException missingEnquiry() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Admission enquiry not found.");
    }

    private static String singleRecipient(String email) {
        try {
            var address = new InternetAddress(email, true);
            address.validate();
            if (!address.isGroup() && email.equals(address.getAddress())) return email;
        } catch (AddressException ignored) {
            // Historical submissions may contain an address the mail server cannot accept.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This enquiry has an invalid email address. Use the phone number to follow up.");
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
