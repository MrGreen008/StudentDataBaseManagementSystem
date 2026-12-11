package edu.vishvaya.portal.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface StudentWorkspace {
    Map<String, Object> profile(UUID student);
    List<Map<String, Object>> curriculum(UUID student);
    Map<String, List<Map<String, Object>>> calendar(UUID student, LocalDate month);
    byte[] photo(UUID student);
    void saveBio(UUID student, String bio);
    void savePhoto(UUID student, byte[] data);
    void removePhoto(UUID student);
}
