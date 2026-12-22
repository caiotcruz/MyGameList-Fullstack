package com.caiotcruz.mygamelist.service;

import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@lombok.RequiredArgsConstructor
public class SanctionService {
    public enum Kind { SUSPEND, BAN }
    public enum Filter { ACTIVE, ALL, BANNED, SUSPENDED, REVOKED, EXPIRED }
    public record Apply(@NotNull Kind kind, Integer days,
                        @NotBlank @Size(max=300) String reason,
                        @NotBlank @Size(max=2000) String note,
                        @Positive Long reportId, @PositiveOrZero Long revision,
                        @NotNull @PositiveOrZero Long expectedLastId) {}
    public record Revoke(@NotBlank @Size(max=2000) String note) {}
    public record Account(long id,String name,boolean protectedAccount,long lastId,Long activeId,boolean banned) {}
    public record Entry(long id,long userId,String name,String actor,Long reportId,String reason,String note,
                        Instant startedAt,Instant endsAt,Instant revokedAt,String revokedBy,String revocationNote,
                        String state) {}
    public record Page(List<Entry> items,boolean more) {}

    private final CommunitySafety safety;
    private final StaffAccess staff;
    private final UserLocks locks;
    private final ReportService reports;
    private final JdbcTemplate db;

    private long manager() {
        long actor=safety.me().getId();
        var role=staff.role(actor);
        if(role!=StaffAccess.Role.ADMIN && role!=StaffAccess.Role.OWNER)
            throw new ResponseStatusException(FORBIDDEN,"Acesso restrito à administração.");
        return actor;
    }

    public Account account(long id) {
        long actor=manager();
        boolean fixed=actor==id || staff.role(id)!=StaffAccess.Role.USER;
        return db.query("""
            SELECT u.name,coalesce(s.id,0),s.revoked_at IS NULL AND
              (s.ends_at IS NULL OR s.ends_at>clock_timestamp()) AND s.id IS NOT NULL,s.ends_at IS NULL
            FROM tb_users u LEFT JOIN LATERAL (
              SELECT id,ends_at,revoked_at FROM tb_sanctions WHERE user_id=u.id ORDER BY id DESC LIMIT 1
            ) s ON true WHERE u.id=? AND u.enabled
            """,(rs,n)->new Account(id,rs.getString(1),fixed,rs.getLong(2),
                rs.getBoolean(3)?rs.getLong(2):null,rs.getBoolean(3)&&rs.getBoolean(4)),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND,"Perfil ativo não encontrado."));
    }

    private Account locked(long actor,long id) {
        if(actor==id) throw new ResponseStatusException(FORBIDDEN,"Você não pode alterar a própria conta.");
        locks.lock(actor,id);
        var user=account(id); // Recheck both roles after acquiring the same locks as staff changes.
        if(user.protectedAccount()) throw new ResponseStatusException(FORBIDDEN,"Membros da equipe estão protegidos.");
        return user;
    }

    @Transactional
    public void apply(long id,Apply form) {
        long actor=manager();
        boolean ban=form.kind()==Kind.BAN;
        if((ban && form.days()!=null) || (!ban && (form.days()==null || !Set.of(1,3,7,14,30).contains(form.days())))
                || (form.reportId()==null)!=(form.revision()==null))
            throw new ResponseStatusException(BAD_REQUEST,"Duração ou referência de denúncia inválida.");
        Account target=locked(actor,id);
        if(target.lastId()!=form.expectedLastId() || target.activeId()!=null)
            throw new ResponseStatusException(CONFLICT,"Esta conta já tem uma restrição ou o histórico mudou.");
        if(form.reportId()!=null) {
            var cases=db.queryForList("""
                SELECT status FROM tb_content_reports WHERE id=? AND reported_user_id=? AND reporter_id IS DISTINCT FROM ? FOR UPDATE
                """,String.class,form.reportId(),id,actor);
            if(cases.isEmpty())throw new ResponseStatusException(NOT_FOUND,"Denúncia indisponível.");
            if(!"REVIEWING".equals(cases.get(0)))throw new ResponseStatusException(CONFLICT,"A denúncia não está em análise.");
            reports.review(form.reportId(),new ReportService.Decision(form.revision(),ReportService.Status.RESOLVED,
                ban?"Banimento aplicado.":"Suspensão aplicada por "+form.days()+" dia(s)."));
        }
        Instant now=Instant.now();
        Timestamp end=ban?null:Timestamp.from(now.plus(form.days(),ChronoUnit.DAYS));
        db.update("""
            INSERT INTO tb_sanctions(user_id,actor_id,report_id,reason,note,started_at,ends_at)
            VALUES (?,?,?,?,?,?,?)
            """,id,actor,form.reportId(),form.reason().strip(),form.note().strip(),Timestamp.from(now),end);
        db.update("""
            UPDATE tb_users SET token_version=token_version+1,banned=?,suspended_until=?,restriction_reason=?
            WHERE id=?
            """,ban,end,form.reason().strip(),id);
    }

    @Transactional
    public void revoke(long id,long sanction,Revoke form) {
        long actor=manager();
        var target=locked(actor,id);
        if(!Objects.equals(target.activeId(),sanction) || db.update("""
                UPDATE tb_sanctions SET revoked_at=clock_timestamp(),revoked_by=?,revocation_note=?
                WHERE id=? AND user_id=? AND revoked_at IS NULL AND (ends_at IS NULL OR ends_at>clock_timestamp())
                """,actor,form.note().strip(),sanction,id)!=1)
            throw new ResponseStatusException(CONFLICT,"A restrição não está mais ativa.");
        db.update("""
            UPDATE tb_users SET token_version=token_version+1,banned=false,suspended_until=NULL,restriction_reason=NULL
            WHERE id=?
            """,id);
    }

    private static Instant instant(Timestamp value){return value==null?null:value.toInstant();}

    public Page list(Filter filter,Long userId,int page) {
        manager();
        if(page<0 || page>100000)throw new IllegalArgumentException();
        var args=new ArrayList<Object>();
        String condition="";
        if(userId!=null){condition=" WHERE s.user_id=? ";args.add(userId);}
        String where=switch(filter){
            case ALL -> "";
            case ACTIVE -> " WHERE state IN ('BANNED','SUSPENDED') ";
            default -> {args.add(filter.name());yield " WHERE state=? ";}
        };
        args.add(page*15);
        var rows=db.query("""
            SELECT * FROM (
              SELECT s.*,u.name,a.name AS actor,r.name AS revoker,
                CASE WHEN s.revoked_at IS NOT NULL THEN 'REVOKED'
                     WHEN s.ends_at IS NULL THEN 'BANNED'
                     WHEN s.ends_at<=statement_timestamp() THEN 'EXPIRED' ELSE 'SUSPENDED' END AS state
              FROM tb_sanctions s JOIN tb_users u ON u.id=s.user_id
              LEFT JOIN tb_users a ON a.id=s.actor_id LEFT JOIN tb_users r ON r.id=s.revoked_by
            """+condition+") history "+where+" ORDER BY id DESC LIMIT 16 OFFSET ?",
            (rs,n)->new Entry(rs.getLong("id"),rs.getLong("user_id"),rs.getString("name"),rs.getString("actor"),
                rs.getObject("report_id",Long.class),rs.getString("reason"),rs.getString("note"),
                instant(rs.getTimestamp("started_at")),instant(rs.getTimestamp("ends_at")),instant(rs.getTimestamp("revoked_at")),
                rs.getString("revoker"),rs.getString("revocation_note"),rs.getString("state")),args.toArray());
        return new Page(rows.stream().limit(15).toList(),rows.size()>15);
    }
}
