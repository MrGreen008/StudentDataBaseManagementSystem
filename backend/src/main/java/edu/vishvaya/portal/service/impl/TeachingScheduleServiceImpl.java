package edu.vishvaya.portal.service.impl;

import edu.vishvaya.portal.api.TeachingScheduleController.*;
import edu.vishvaya.portal.persistence.AcademicRepository;
import edu.vishvaya.portal.persistence.AccountRepository;
import edu.vishvaya.portal.persistence.AttendanceRepository;
import edu.vishvaya.portal.persistence.TeachingScheduleRepository;
import edu.vishvaya.portal.security.AccountPrincipal;
import edu.vishvaya.portal.service.TeachingScheduleService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TeachingScheduleServiceImpl implements TeachingScheduleService {
    private final TeachingScheduleRepository schedules;
    private final AcademicRepository academic;
    private final AttendanceRepository attendance;
    private final AccountRepository accounts;

    public TeachingScheduleServiceImpl(TeachingScheduleRepository schedules, AcademicRepository academic,
                                       AttendanceRepository attendance, AccountRepository accounts) {
        this.schedules=schedules;
        this.academic=academic;
        this.attendance=attendance;
        this.accounts=accounts;
    }

    @Override public List<Map<String,Object>> slots() {
        return schedules.slots();
    }

    @Override @Transactional
    public void save(UUID id, Slot slot, AccountPrincipal principal) {
        lock(principal);
        if (!slot.endTime().isAfter(slot.startTime()) || (slot.active() && !schedules.canSchedule(slot))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Choose an assigned instructor, increasing times, and an active term with a semester number.");
        }
        if (!schedules.save(id,slot,principal.id().toString())) throw conflict("This slot changed. Reload it.");
        if (slot.active() && schedules.hasConflict(id)) throw conflict("This slot conflicts with a room, instructor or cohort.");
        schedules.updateOccurrences(id,slot.active(),principal.id().toString());
    }

    @Override public List<Map<String,Object>> attendanceSummary(UUID student) {
        return schedules.attendanceSummary(student);
    }

    @Override @Transactional
    public void confirmAttendance(UUID id, long revision, AccountPrincipal principal) {
        lock(principal);
        var session = classRegister(id,principal);
        if (academic.termClosed(id) || "CANCELLED".equals(session.get("state"))) {
            throw conflict("This register is closed.");
        }
        if (session.get("attendance_confirmed_at") != null) return;
        if (!attendance.confirm(id,revision,principal.id().toString())) {
            throw conflict("Confirm after the class starts. If the register changed, reload it first.");
        }
    }

    @Override @Transactional
    public void liveMark(UUID id, UUID student, LiveMark input, AccountPrincipal principal) {
        lock(principal);
        var session=classRegister(id,principal);
        boolean finalized="SUBMITTED".equals(session.get("state"));
        if (academic.termClosed(id) || (!finalized && !"SCHEDULED".equals(session.get("state")))
                || ((Timestamp) session.get("starts_at")).toInstant().isAfter(Instant.now())) {
            throw conflict("This register is closed or the class has not started.");
        }
        if (!finalized && session.get("attendance_confirmed_at") == null) {
            throw conflict("Confirm that the class took place before marking attendance.");
        }
        if (attendance.roster(id).stream().noneMatch(row->student.equals(row.get("student_id")))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Student is outside this class register.");
        }
        if (finalized && (input.reason()==null || input.reason().isBlank() || input.revision()==null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Give a reason to correct this finalized mark.");
        }
        boolean notedChange=input.revision()!=null && input.reason()!=null && !input.reason().isBlank();
        boolean saved=(finalized || notedChange)?attendance.correctMark(id,student,input,principal.id().toString())
                :attendance.liveMark(id,student,input,principal.id().toString());
        if (!saved) {
            throw conflict("This mark changed. Reload the register.");
        }
    }

    @Override public List<Map<String,Object>> attendanceTerms() {
        return schedules.attendanceTerms();
    }

    private Map<String,Object> classRegister(UUID id, AccountPrincipal principal) {
        if (!"ADMIN".equals(principal.role()) && !academic.assigned(id,principal.id())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Class not found.");
        }
        return academic.session(id)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Class not found."));
    }

    @Override @Transactional
    public void archive(String term, AccountPrincipal principal) {
        lock(principal);
        if (schedules.unresolved(term)) throw conflict("Finish open registers and resolve discrepancies before archiving.");
        if (!schedules.archive(term,principal.id())) throw conflict("Archive after the term ends. This term may already be archived.");
    }

    private void lock(AccountPrincipal principal) {
        accounts.lockIdentity();
        if (accounts.byId(principal.id()).filter(a->a.enabled() && !a.passwordChangeRequired()
                && a.securityVersion()==principal.version() && a.role().equals(principal.role())).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"This session is no longer authorized.");
        }
    }

    private static ResponseStatusException conflict(String detail) {
        return new ResponseStatusException(HttpStatus.CONFLICT,detail);
    }
}
