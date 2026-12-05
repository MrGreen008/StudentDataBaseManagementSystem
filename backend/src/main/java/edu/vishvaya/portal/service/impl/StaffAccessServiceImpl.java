package edu.vishvaya.portal.service.impl;

import edu.vishvaya.portal.persistence.AccountRepository;
import edu.vishvaya.portal.persistence.RegistrationRepository;
import edu.vishvaya.portal.persistence.StaffAccessRepository;
import edu.vishvaya.portal.service.PortalMailService;
import edu.vishvaya.portal.service.StaffAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class StaffAccessServiceImpl implements StaffAccessService {
    private final AccountRepository accounts;
    private final StaffAccessRepository requests;
    private final RegistrationRepository registration;
    private final PasswordEncoder passwords;
    private final PortalMailService mail;
    private final SecureRandom random=new SecureRandom();

    public StaffAccessServiceImpl(AccountRepository accounts,StaffAccessRepository requests,
                                  RegistrationRepository registration,PasswordEncoder passwords,PortalMailService mail) {
        this.accounts=accounts;
        this.requests=requests;
        this.registration=registration;
        this.passwords=passwords;
        this.mail=mail;
    }

    @Override
    public List<Map<String,Object>> list(UUID actor) {
        requireOwner(actor);
        return requests.list();
    }

    @Override @Transactional
    public void decide(UUID id,boolean approved,String message,UUID actor) {
        accounts.lockIdentity();
        requireOwner(actor);
        String note=message==null?null:message.strip();
        if (!approved && (note==null || note.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Enter a reason to include in the decline email.");
        }
        var request=requests.pending(id).orElseThrow(()->new ResponseStatusException(
                HttpStatus.CONFLICT,"This request has already been reviewed or is unavailable."));
        String email=(String)request.get("email");
        String role=(String)request.get("role");
        String portal=role.equals("ADMIN")?"Administration":"Faculty";
        mail.requireConfigured();

        if (!approved) {
            requests.decide(id,"DECLINED",note,null,actor);
            mail.send(email,"Vishvaya access request decision",
                    "Your request for the "+portal+" portal was declined.\n\n"+note);
            return;
        }

        String login=(String)request.get("login");
        String name=(String)request.get("full_name_key");
        String mobile=(String)request.get("mobile_number");
        if (registration.duplicate(login,email,name,mobile) || requests.pendingIdentity(login,email,name,mobile,id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"This username, email, or contact identity is in use.");
        }
        byte[] bytes=new byte[18];
        random.nextBytes(bytes);
        String temporary=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID account=UUID.randomUUID();
        accounts.insert(account,login,(String)request.get("display_name"),passwords.encode(temporary),role,actor.toString());
        registration.contact(account,email,name,mobile);
        requests.decide(id,"APPROVED",note,account,actor);
        mail.send(email,"Vishvaya access request approved",
                "Your "+portal+" portal request was approved.\nUsername: "+login+
                "\nTemporary password: "+temporary+"\nSign in to the "+portal+
                " portal and change your temporary password."+(note==null || note.isEmpty()?"":"\n\n"+note));
    }

    private void requireOwner(UUID actor) {
        if (accounts.byId(actor).filter(a->a.owner() && a.enabled() && !a.passwordChangeRequired()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Only the portal owner can review staff access.");
        }
    }
}
