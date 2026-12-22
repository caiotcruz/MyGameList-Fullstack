package com.caiotcruz.mygamelist.service;

import java.util.*;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class StaffAccess {
    public enum Role { USER, MODERATOR, ADMIN, OWNER }
    public record Member(long id,String name,Role role,boolean fixed) {}
    private final JdbcTemplate db;
    private final UserLocks locks;
    private final long owner;
    private final Set<Long> legacy;

    public StaffAccess(JdbcTemplate db,UserLocks locks,@Value("${app.owner-id:0}") long owner,
                       @Value("${app.moderator-ids:}") String moderators) {
        this.db=db;
        this.locks=locks;
        this.owner=owner;
        legacy=Arrays.stream(moderators.split(",")).map(String::trim).filter(s->!s.isEmpty())
            .map(Long::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    private boolean fixed(long id) { return id==owner || legacy.contains(id); }
    private Role resolve(long id,String saved) {
        if(id==owner && id>0) return Role.OWNER;
        if(legacy.contains(id)) return Role.MODERATOR;
        return saved==null ? Role.USER : Role.valueOf(saved);
    }
    public Role role(long id) {
        if(fixed(id)) return resolve(id,null);
        return resolve(id,db.queryForList("SELECT role FROM tb_staff WHERE user_id=?",String.class,id)
            .stream().findFirst().orElse(null));
    }
    private Role manager(long actor) {
        Role r=role(actor);
        if(r!=Role.OWNER && r!=Role.ADMIN) throw new ResponseStatusException(FORBIDDEN,"Acesso restrito à administração.");
        return r;
    }
    private static final String USERS="""
        SELECT u.id,u.name,s.role FROM tb_users u LEFT JOIN tb_staff s ON s.user_id=u.id
        WHERE u.enabled AND
        """;
    public List<Member> members(long actor,Long id) {
        manager(actor);
        Set<Long> fixedIds=new HashSet<>(legacy);
        fixedIds.add(owner);
        return new NamedParameterJdbcTemplate(db).query(USERS+
            (id==null?" (s.user_id IS NOT NULL OR u.id IN (:fixed))":" u.id=:id")+" ORDER BY lower(u.name),u.id",
            Map.of("fixed",fixedIds,"id",id==null?0L:id),
            (rs,n)->new Member(rs.getLong(1),rs.getString(2),resolve(rs.getLong(1),rs.getString(3)),fixed(rs.getLong(1))));
    }

    @Transactional
    public void change(long actor,long target,Role expected,Role next) {
        manager(actor);
        if(actor==target || fixed(target) || next==Role.OWNER) throw new ResponseStatusException(FORBIDDEN,"Conta protegida.");
        locks.lock(actor,target);
        Role by=manager(actor), current=role(target);
        if(by!=Role.OWNER && (current==Role.ADMIN || next==Role.ADMIN))
            throw new ResponseStatusException(FORBIDDEN,"Somente o proprietário gerencia administradores.");
        if(current!=expected || current==next) throw new ResponseStatusException(CONFLICT,"Atualize a equipe antes de continuar.");
        if(next==Role.USER) db.update("DELETE FROM tb_staff WHERE user_id=?",target);
        else {
            if(!Boolean.TRUE.equals(db.queryForObject("SELECT enabled AND NOT banned AND (suspended_until IS NULL OR suspended_until<=clock_timestamp()) FROM tb_users WHERE id=?",Boolean.class,target)))
                throw new ResponseStatusException(CONFLICT,"Conta inativa ou com restrição de acesso.");
            db.update("INSERT INTO tb_staff(user_id,role) VALUES (?,?) ON CONFLICT(user_id) DO UPDATE SET role=excluded.role",target,next.name());
        }
        db.update("INSERT INTO tb_staff_log(actor_id,subject_id,previous_role,next_role) VALUES (?,?,?,?)",
                actor,target,current.name(),next.name());
    }

    public List<Map<String,Object>> log(long actor) {
        manager(actor);
        return db.queryForList("""
            SELECT l.*,a.name AS actor,b.name AS subject FROM tb_staff_log l
            LEFT JOIN tb_users a ON a.id=l.actor_id LEFT JOIN tb_users b ON b.id=l.subject_id
            ORDER BY l.id DESC LIMIT 30
            """);
    }
}
