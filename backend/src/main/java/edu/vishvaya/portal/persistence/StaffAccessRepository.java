package edu.vishvaya.portal.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class StaffAccessRepository {
    private final JdbcTemplate jdbc;

    public StaffAccessRepository(JdbcTemplate jdbc) {
        this.jdbc=jdbc;
    }

    public boolean pendingIdentity(String login,String email,String name,String mobile,UUID except) {
        return jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM staff_access_request
                    WHERE state='PENDING' AND id IS DISTINCT FROM ?
                      AND (login IN (?,?) OR email IN (?,?) OR (full_name_key=? AND mobile_number=?)))
                """,Boolean.class,except,login,email,login,email,name,mobile);
    }

    public void insert(UUID id,String login,String displayName,String normalizedName,String email,String mobile,String role) {
        jdbc.update("""
                INSERT INTO staff_access_request(id,login,display_name,full_name_key,email,mobile_number,role)
                VALUES (?,?,?,?,?,?,?)
                """,id,login,displayName,normalizedName,email,mobile,role);
    }

    public List<Map<String,Object>> list() {
        return jdbc.queryForList("""
                SELECT id,login,display_name,email,mobile_number,role,state,decision_message,created_at,reviewed_at
                FROM staff_access_request ORDER BY (state='PENDING') DESC,created_at DESC,id
                """);
    }

    public Optional<Map<String,Object>> pending(UUID id) {
        return jdbc.queryForList("SELECT * FROM staff_access_request WHERE id=? AND state='PENDING' FOR UPDATE",id)
                .stream().findFirst();
    }

    public void decide(UUID id,String next,String note,UUID account,UUID actor) {
        jdbc.update("""
                UPDATE staff_access_request SET state=?,decision_message=?,created_account_id=?,
                    reviewed_by=?,reviewed_at=CURRENT_TIMESTAMP,updated_by=? WHERE id=?
                """,next,note,account,actor,actor.toString(),id);
    }
}
