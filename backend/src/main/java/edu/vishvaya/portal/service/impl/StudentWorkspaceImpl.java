package edu.vishvaya.portal.service.impl;

import edu.vishvaya.portal.persistence.AcademicRepository;
import edu.vishvaya.portal.persistence.AttendanceRepository;
import edu.vishvaya.portal.persistence.ExamRepository;
import edu.vishvaya.portal.persistence.PortalNoticeRepository;
import edu.vishvaya.portal.persistence.StudentWorkspaceRepository;
import edu.vishvaya.portal.persistence.TeachingScheduleRepository;
import edu.vishvaya.portal.service.StudentWorkspace;
import edu.vishvaya.portal.service.ProfilePhoto;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class StudentWorkspaceImpl implements StudentWorkspace {
    private static final ZoneId CAMPUS = ZoneId.of("Asia/Kolkata");
    private final StudentWorkspaceRepository students;
    private final AcademicRepository academic;
    private final AttendanceRepository attendance;
    private final ExamRepository exams;
    private final PortalNoticeRepository notices;
    private final TeachingScheduleRepository teaching;

    public StudentWorkspaceImpl(StudentWorkspaceRepository students, AcademicRepository academic,
                                AttendanceRepository attendance, ExamRepository exams, PortalNoticeRepository notices,
                                TeachingScheduleRepository teaching) {
        this.students = students;
        this.academic = academic;
        this.attendance = attendance;
        this.exams = exams;
        this.notices = notices;
        this.teaching = teaching;
    }

    @Override
    public Map<String, Object> profile(UUID student) {
        return students.profile(student);
    }

    @Override
    public List<Map<String, Object>> curriculum(UUID student) {
        return students.curriculum(student);
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String, List<Map<String, Object>>> calendar(UUID student, LocalDate month) {
        if (month.getYear() < 1900 || month.getYear() > 9999 || month.getDayOfMonth() != 1) {
            throw badRequest("Choose the first day of a valid calendar month.");
        }
        var period = YearMonth.from(month);
        var start = month.atStartOfDay(CAMPUS).toOffsetDateTime();
        var end = month.plusMonths(1).atStartOfDay(CAMPUS).toOffsetDateTime();
        return Map.of(
                "classes", academic.timetable("STUDENT", student, start, end),
                "attendance", attendance.history(student).stream().filter(row -> inMonth(row, period)).toList(),
                "holidays", teaching.holidays(month,month.plusMonths(1)),
                "exams", exams.schedules("STUDENT", student).stream()
                        .filter(row -> !"CANCELLED".equals(row.get("state")) && inMonth(row, period)).toList(),
                "notices", notices.inbox(student).stream()
                        .filter(row -> row.get("event_on") instanceof String date && period.equals(YearMonth.from(LocalDate.parse(date))))
                        .toList());
    }

    private static boolean inMonth(Map<String, Object> row, YearMonth period) {
        return period.equals(YearMonth.from(((Timestamp) row.get("starts_at")).toInstant().atZone(CAMPUS)));
    }

    @Override
    public byte[] photo(UUID student) {
        return students.photo(student).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No profile photo."));
    }

    @Override
    @Transactional
    public void saveBio(UUID student, String bio) {
        students.saveBio(student, bio.strip());
    }

    @Override
    @Transactional
    public void savePhoto(UUID student, byte[] data) {
        students.savePhoto(student, ProfilePhoto.jpeg(data));
    }

    @Override
    @Transactional
    public void removePhoto(UUID student) {
        students.removePhoto(student);
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
