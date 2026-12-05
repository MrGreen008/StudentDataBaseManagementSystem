package edu.vishvaya.portal.service;

import edu.vishvaya.portal.persistence.AccountRepository;
import edu.vishvaya.portal.persistence.AttendanceRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@EnableScheduling
@ConditionalOnProperty(name="portal.attendance.auto-close",matchIfMissing=true)
public class AttendanceCompletion {
    private final AccountRepository accounts;
    private final AttendanceRepository attendance;

    public AttendanceCompletion(AccountRepository accounts,AttendanceRepository attendance) {
        this.accounts=accounts;
        this.attendance=attendance;
    }

    @Scheduled(fixedDelayString="${portal.attendance.close-delay-ms:10000}",
               initialDelayString="${portal.attendance.close-delay-ms:10000}")
    @Transactional
    public void closeEndedRegisters() {
        accounts.lockIdentity();
        attendance.dueRegisters(50).forEach(attendance::closeWithAbsences);
    }
}
