package edu.vishvaya.portal.service;

import edu.vishvaya.portal.persistence.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@Service
public class PortalDocumentService {
    public record Document(String name,byte[] bytes) {
        public Document {
            bytes = bytes.clone();
        }

        @Override public byte[] bytes() {
            return bytes.clone();
        }

        @Override public boolean equals(Object other) {
            return other instanceof Document document
                    && Objects.equals(name, document.name) && Arrays.equals(bytes, document.bytes);
        }

        @Override public int hashCode() {
            return 31 * Objects.hashCode(name) + Arrays.hashCode(bytes);
        }

        @Override public String toString() {return "Document[redacted]";}
    }
    private final PortalNoticeRepository notices;
    private final AccountRepository accounts;
    public PortalDocumentService(PortalNoticeRepository notices,AccountRepository accounts) {
        this.notices=notices;this.accounts=accounts;
    }
    @Transactional
    public void approve(UUID id,long revision,boolean approved,UUID actor) {
        notices.lockIdentity();
        if(!notices.approve(id,revision,approved,actor))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Notice changed or is no longer pending. Refresh and review again.");
    }
    @Transactional
    public void upload(UUID id,MultipartFile file,UUID actor) {
        notices.lockIdentity();
        var account=accounts.byId(actor).orElseThrow();
        boolean admin=account.role().equals("ADMIN");
        var notice=notices.attachmentOwner(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        if(!account.enabled() || (!admin && (!account.role().equals("FACULTY")
                || !actor.toString().equals(notice.get("created_by"))
                || !notices.teaches(actor,(String)notice.get("cohort_code")))))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        Document document = readPdf(file);
        notices.attach(id,document.name(),document.bytes(),actor,admin);
    }

    public static Document readPdf(MultipartFile file) {
        if(file.isEmpty() || file.getSize()>5*1024*1024)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a PDF of up to 5 MB.");
        try {
            byte[] bytes=file.getBytes();
            if(bytes.length<5 || !new String(bytes,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Only PDF documents are supported.");
            String name=Optional.ofNullable(file.getOriginalFilename()).orElse("document.pdf")
                .replaceAll("[^a-zA-Z0-9._ -]","_");
            name=name.substring(0,Math.min(170,name.length()));
            if(!name.toLowerCase(Locale.ROOT).endsWith(".pdf")) name+=".pdf";
            return new Document(name,bytes);
        } catch(java.io.IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unable to read document.");
        }
    }
    public Document download(UUID id,UUID actor) {
        var notice=notices.downloadableAttachment(id,actor)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        return new Document((String)notice.get("attachment_name"),(byte[])notice.get("attachment_data"));
    }
}
