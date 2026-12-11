package edu.vishvaya.portal.service;

import edu.vishvaya.portal.api.TeachingScheduleController.*;
import edu.vishvaya.portal.security.AccountPrincipal;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface TeachingScheduleService {
    List<Map<String,Object>> slots();
    void save(UUID id, Slot slot, AccountPrincipal principal);
    List<Map<String,Object>> attendanceSummary(UUID student);
    void confirmAttendance(UUID session, long revision, AccountPrincipal principal);
    void liveMark(UUID session, UUID student, LiveMark mark, AccountPrincipal principal);
    List<Map<String,Object>> attendanceTerms();
    void archive(String term, AccountPrincipal principal);
}
