package edu.vishvaya.portal.service;

import edu.vishvaya.portal.persistence.AccountRepository;
import edu.vishvaya.portal.persistence.StaffPresenceRepository;
import edu.vishvaya.portal.security.AccountPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class StaffPresenceService {
    public enum Punch { CHECK_IN, CHECK_OUT }
    private static final ZoneId CAMPUS=ZoneId.of("Asia/Kolkata");
    private static final LocalTime CONFIRMATION=LocalTime.of(10,0);
    private final StaffPresenceRepository presence;
    private final AccountRepository accounts;

    public StaffPresenceService(StaffPresenceRepository presence,AccountRepository accounts) {
        this.presence=presence;
        this.accounts=accounts;
    }

    public List<Map<String,Object>> directory(AccountPrincipal principal) {
        var now=ZonedDateTime.now(CAMPUS);
        return presence.directory(principal.id(),principal.role(),now.toLocalDate()).stream()
                .<Map<String,Object>>map(row->{
                    var result=new LinkedHashMap<String,Object>(row);
                    result.put("availability",availability(row,now.toLocalTime(),principal.role().equals("STUDENT")));
                    if (principal.role().equals("STUDENT")) {
                        result.remove("id");
                        result.remove("planned_state");
                        if (now.toLocalTime().isBefore(CONFIRMATION)) {
                            result.remove("checked_in_at");
                            result.remove("checked_out_at");
                            result.remove("available_until");
                        }
                    }
                    return result;
                }).toList();
    }

    private static String availability(Map<String,Object> row,LocalTime now,boolean student) {
        if (student && now.isBefore(CONFIRMATION)) return "CONFIRMATION_PENDING";
        if (row.get("checked_out_at")!=null) return "CHECKED_OUT";
        if (row.get("checked_in_at")!=null) {
            return now.isBefore(LocalTime.parse((String)row.get("available_until")))?"AVAILABLE":"WINDOW_ENDED";
        }
        return "LEAVE".equals(row.get("planned_state")) || "UNAVAILABLE".equals(row.get("planned_state"))
                ?"UNAVAILABLE":"NOT_CONFIRMED";
    }

    public List<Map<String,Object>> history(UUID actor) {
        return presence.history(actor);
    }

    @Transactional
    public void checkIn(AccountPrincipal principal,LocalTime until) {
        request(principal,Punch.CHECK_IN,OffsetDateTime.now(),until,null);
    }

    @Transactional
    public void checkOut(AccountPrincipal principal) {
        request(principal,Punch.CHECK_OUT,OffsetDateTime.now(),null,null);
    }

    @Transactional
    public void request(AccountPrincipal principal,Punch punch,OffsetDateTime occurred,LocalTime until,String reason) {
        lockStaff(principal);
        var day=validate(punch,occurred,until).toLocalDate();
        if (!presence.recordPunch(UUID.randomUUID(),principal.id(),punch.name(),occurred,day,until,reason,
                "PORTAL","PENDING",principal.id().toString())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"A request for that punch and date is already pending.");
        }
    }

    public List<Map<String,Object>> requests(AccountPrincipal principal) {
        return presence.punches(principal.id(),principal.role().equals("ADMIN"));
    }

    @Transactional
    public void recordStaffAttendance(AccountPrincipal principal,UUID staff,Punch punch,OffsetDateTime occurred,
                                      LocalTime until,String reason) {
        lockStaff(principal);
        if (!"ADMIN".equals(principal.role()) || staff.equals(principal.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Another administrator must record your attendance.");
        }
        requireStaff(staff);
        if (reason==null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Enter a reason for recording this staff punch.");
        }
        var day=validate(punch,occurred,until).toLocalDate();
        UUID id=UUID.randomUUID();
        String actor=principal.id().toString();
        if (!presence.recordPunch(id,staff,punch.name(),occurred,day,until,reason.strip(),"PORTAL","PENDING",actor)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Review the existing pending punch request for that date.");
        }
        apply(id,staff,punch,occurred,until,actor);
        presence.review(id,true,reason.strip(),principal.id());
    }

    @Transactional
    public void review(AccountPrincipal principal,UUID id,boolean approved,String note) {
        lockStaff(principal);
        if (!principal.role().equals("ADMIN")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var request=presence.punch(id).filter(r->"PORTAL".equals(r.get("source")) && "PENDING".equals(r.get("state")))
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Pending request not found."));
        UUID staff=(UUID)request.get("account_id");
        if (staff.equals(principal.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Another administrator must review your request.");
        }
        if (approved) {
            requireStaff(staff);
            var occurred=((Timestamp)request.get("punch_time")).toInstant().atOffset(java.time.ZoneOffset.UTC);
            var storedTime=(java.sql.Time)request.get("available_until");
            apply(id,staff,Punch.valueOf((String)request.get("punch")),occurred,
                    storedTime==null?null:storedTime.toLocalTime(),principal.id().toString());
        }
        presence.review(id,approved,note,principal.id());
    }

    @Transactional
    public void devicePunch(UUID event,UUID staff,Punch punch,OffsetDateTime occurred,LocalTime until) {
        occurred=occurred.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if (until!=null) until=until.truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        accounts.lockIdentity();
        var previous=presence.punch(event);
        if (previous.isPresent()) {
            var row=previous.get();
            var stored=((Timestamp)row.get("punch_time")).toInstant();
            var storedTime=(java.sql.Time)row.get("available_until");
            if ("DEVICE".equals(row.get("source")) && staff.equals(row.get("account_id"))
                    && punch.name().equals(row.get("punch")) && stored.equals(occurred.toInstant())
                    && java.util.Objects.equals(until,storedTime==null?null:storedTime.toLocalTime())) return;
            throw new ResponseStatusException(HttpStatus.CONFLICT,"That event identifier is already in use.");
        }
        requireStaff(staff);
        var when=validate(punch,occurred,until);
        presence.recordPunch(event,staff,punch.name(),occurred,when.toLocalDate(),until,null,"DEVICE","APPROVED","SYSTEM");
        apply(event,staff,punch,occurred,until,"SYSTEM");
    }

    private void requireStaff(UUID staff) {
        if (accounts.byId(staff).filter(a->a.enabled() && List.of("ADMIN","FACULTY").contains(a.role())).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Active staff account not found.");
        }
    }

    private ZonedDateTime validate(Punch punch,OffsetDateTime occurred,LocalTime until) {
        var time=occurred.atZoneSameInstant(CAMPUS);
        var now=ZonedDateTime.now(CAMPUS);
        if (time.isAfter(now) || time.toLocalDate().isBefore(now.toLocalDate().minusDays(7))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a punch time within the last seven campus days.");
        }
        if ((punch==Punch.CHECK_IN && (until==null || !until.isAfter(time.toLocalTime())))
                || (punch==Punch.CHECK_OUT && until!=null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Expected departure must follow check-in on the same campus day.");
        }
        return time;
    }

    private void apply(UUID id,UUID staff,Punch punch,OffsetDateTime occurred,LocalTime until,String actor) {
        var day=occurred.atZoneSameInstant(CAMPUS).toLocalDate();
        boolean applied=punch==Punch.CHECK_IN?presence.checkIn(id,staff,day,occurred,until,actor)
                :presence.checkOut(staff,day,occurred,actor);
        if (!applied) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "This punch conflicts with the existing attendance. Apply a matching check-in before checking out.");
    }

    private void lockStaff(AccountPrincipal principal) {
        accounts.lockIdentity();
        if (accounts.byId(principal.id()).filter(account->account.enabled() && !account.passwordChangeRequired()
                && account.securityVersion()==principal.version() && account.role().equals(principal.role())
                && !account.role().equals("STUDENT")).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"A staff session is required.");
        }
    }
}
