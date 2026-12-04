package edu.vishvaya.portal.service;

import edu.vishvaya.portal.persistence.AccountRepository;
import edu.vishvaya.portal.persistence.CollegeRepository;
import edu.vishvaya.portal.persistence.ExamRepository;
import edu.vishvaya.portal.persistence.FacultyWorkspaceRepository;
import edu.vishvaya.portal.security.AccountPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class FacultyWorkspaceService {
    private final FacultyWorkspaceRepository workspace;
    private final CollegeRepository college;
    private final ExamRepository exams;
    private final AccountRepository accounts;

    public FacultyWorkspaceService(FacultyWorkspaceRepository workspace,CollegeRepository college,
                                   ExamRepository exams,AccountRepository accounts) {
        this.workspace=workspace;
        this.college=college;
        this.exams=exams;
        this.accounts=accounts;
    }

    public Map<String,Object> profile(UUID actor) {
        return workspace.profile(actor);
    }

    @Transactional
    public void saveProfile(AccountPrincipal actor,String bio,String interests,String publications,String research,String patents) {
        lock(actor,"FACULTY");
        workspace.saveProfile(actor.id(),bio.strip(),interests.strip(),publications.strip(),research.strip(),patents.strip());
    }

    public byte[] photo(UUID actor) {
        return workspace.photo(actor).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"No profile photo."));
    }

    @Transactional
    public void savePhoto(AccountPrincipal actor,byte[] photo) {
        byte[] prepared=photo==null?null:ProfilePhoto.jpeg(photo);
        lock(actor,"FACULTY");
        workspace.savePhoto(actor.id(),prepared);
    }

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,List<Map<String,Object>>> calendar(UUID faculty,String offering,LocalDate month) {
        if (month.getDayOfMonth()!=1 || month.getYear()<1900 || month.getYear()>9998) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose the first day of a valid month.");
        }
        if (college.faculty(faculty).stream().noneMatch(row->offering.equals(row.get("code")))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Teaching assignment not found.");
        }
        return Map.of("sessions",workspace.calendar(faculty,offering,month),
                "roster",workspace.monthlyRoster(faculty,offering,month));
    }

    public List<Map<String,Object>> duties(UUID faculty) {
        return workspace.duties(faculty);
    }

    public List<Map<String,Object>> invigilators(UUID exam) {
        return workspace.assignedInvigilators(exam);
    }

    @Transactional
    public void assignDuty(UUID exam,UUID faculty,boolean active,AccountPrincipal actor) {
        lock(actor,"ADMIN");
        var assessment=exams.exam(exam).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Exam not found."));
        if (active && (!List.of("DRAFT","SCHEDULED").contains(assessment.get("state"))
                || accounts.byId(faculty).filter(a->a.enabled() && a.role().equals("FACULTY")).isEmpty())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Choose active faculty and a draft or scheduled exam.");
        }
        if (active && workspace.conflicts(exam,faculty)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"The faculty member already has an overlapping exam duty.");
        }
        workspace.saveDuty(exam,faculty,active,actor.id());
    }

    private void lock(AccountPrincipal actor,String role) {
        accounts.lockIdentity();
        if (accounts.byId(actor.id()).filter(a->a.enabled() && !a.passwordChangeRequired()
                && a.securityVersion()==actor.version() && a.role().equals(role)).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"An active "+role.toLowerCase(java.util.Locale.ROOT)+" session is required.");
        }
    }
}
