package edu.vishvaya.portal.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface StaffAccessService {
    List<Map<String,Object>> list(UUID actor);
    void decide(UUID id,boolean approved,String message,UUID actor);
}
