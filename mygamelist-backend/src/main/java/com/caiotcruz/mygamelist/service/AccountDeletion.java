package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.infra.messaging.MailOutbox;
import com.caiotcruz.mygamelist.infra.security.VerificationCodes;
import com.caiotcruz.mygamelist.model.User;
import java.security.SecureRandom;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@lombok.RequiredArgsConstructor
public class AccountDeletion {
    private final NamedParameterJdbcTemplate db;
    private final UserLocks locks;
    private final StaffAccess staff;
    private final VerificationCodes codes;
    private final MailOutbox mail;
    private final SecureRandom random = new SecureRandom();

    private User current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof User user))
            throw new ResponseStatusException(UNAUTHORIZED);
        int version = user.getTokenVersion();
        locks.lock(user.getId());
        if (!Boolean.TRUE.equals(db.queryForObject(
                "SELECT token_version=:v FROM tb_users WHERE id=:u",
                Map.of("u",user.getId(),"v",version),Boolean.class)))
            throw new ResponseStatusException(UNAUTHORIZED);
        if (staff.role(user.getId()) == StaffAccess.Role.OWNER)
            throw new ResponseStatusException(FORBIDDEN,"Transfira a propriedade antes de excluir a conta.");
        return user;
    }

    private String scope(User user) {
        return "delete:"+user.getId()+":"+user.getTokenVersion();
    }

    @Transactional
    public void request() {
        var user = current();
        String code = String.format(java.util.Locale.ROOT,"%08d",random.nextInt(100_000_000));
        int changed = db.update("""
            INSERT INTO tb_account_deletion(user_id,token_version,code_hash,expires_at)
            VALUES(:u,:v,:hash,clock_timestamp()+interval '10 minutes')
            ON CONFLICT(user_id) DO UPDATE SET code_hash=excluded.code_hash,
              token_version=excluded.token_version,requested_at=excluded.requested_at,
              expires_at=excluded.expires_at,attempts=0
            WHERE tb_account_deletion.requested_at <= clock_timestamp()-interval '60 seconds'
            """,Map.of("u",user.getId(),"v",user.getTokenVersion(),"hash",codes.hash(scope(user),code)));
        if(changed==0) throw new ResponseStatusException(TOO_MANY_REQUESTS,"Aguarde um minuto antes de reenviar.");
        mail.enqueue(user.getEmail(),"MyGameList • Exclusão definitiva",
            "<p>Para excluir sua conta definitivamente, use o código <strong>"+code+
            "</strong> em até 10 minutos. Só o último código funciona.</p>"+
            "<p>Se não foi você, não compartilhe o código. Revise a segurança da sua conta.</p>",10);
    }

    // Return false instead of throwing so a failed attempt is committed.
    @Transactional
    public boolean confirm(String code) {
        var user = current();
        var args=Map.of("u",user.getId(),"v",user.getTokenVersion());
        var hashes=db.queryForList("""
            UPDATE tb_account_deletion SET attempts=attempts+1
            WHERE user_id=:u AND token_version=:v AND attempts<5 AND expires_at>clock_timestamp()
            RETURNING code_hash
            """,args,String.class);
        if(hashes.isEmpty() || !codes.matches(scope(user),code,hashes.get(0))) return false;
        for(String sql:CLEANUP) db.update(sql,args);
        if(db.update("DELETE FROM tb_users WHERE id=:u AND token_version=:v",args)!=1)
            throw new IllegalStateException("Conta alterada durante exclusão");
        return true;
    }

    private static final String[] CLEANUP = {
        "DELETE FROM mail_outbox WHERE account_id=:u",
        "DELETE FROM tb_avatars WHERE user_id=:u",
        "DELETE FROM tb_account_deletion WHERE user_id=:u",
        "DELETE FROM tb_notifications WHERE user_id=:u OR actor_id=:u OR activity_id IN (SELECT id FROM tb_activities WHERE user_id=:u)",
        "DELETE FROM tb_likes WHERE user_id=:u OR activity_id IN (SELECT id FROM tb_activities WHERE user_id=:u)",
        "DELETE FROM tb_comments WHERE user_id=:u OR activity_id IN (SELECT id FROM tb_activities WHERE user_id=:u)",
        "DELETE FROM tb_activities WHERE user_id=:u",
        "DELETE FROM tb_review_votes WHERE user_id=:u OR review_id IN (SELECT id FROM tb_user_game_list WHERE user_id=:u)",
        "DELETE FROM tb_user_game_list WHERE user_id=:u",
        "DELETE FROM tb_follows WHERE follower_id=:u OR followed_id=:u",
        "DELETE FROM tb_user_blocks WHERE blocker_id=:u OR blocked_id=:u",
        "DELETE FROM tb_custom_comments WHERE user_id=:u OR list_id IN (SELECT id FROM tb_custom_lists WHERE owner_id=:u)",
        "DELETE FROM tb_custom_likes WHERE user_id=:u OR list_id IN (SELECT id FROM tb_custom_lists WHERE owner_id=:u)",
        "DELETE FROM tb_custom_entries WHERE list_id IN (SELECT id FROM tb_custom_lists WHERE owner_id=:u)",
        "DELETE FROM tb_custom_lists WHERE owner_id=:u",
        "DELETE FROM tb_messages WHERE sender_id=:u",
        "DELETE FROM tb_conversations c WHERE (user_a_id=:u OR user_b_id=:u) AND NOT EXISTS (SELECT 1 FROM tb_messages WHERE conversation_id=c.id)",
        """
        UPDATE tb_conversations c SET user_a_id=nullif(user_a_id,:u),user_b_id=nullif(user_b_id,:u),
          last_message_sender_id=null,last_message_preview='Conversa arquivada',
          last_message_at=(SELECT max(sent_at) FROM tb_messages WHERE conversation_id=c.id)
        WHERE user_a_id=:u OR user_b_id=:u
        """,
        "DELETE FROM tb_staff WHERE user_id=:u",
        "UPDATE tb_content_ratings SET reviewed_by=null WHERE reviewed_by=:u",
        "DELETE FROM tb_sanctions WHERE user_id=:u",
        "DELETE FROM tb_report_history WHERE report_id IN (SELECT id FROM tb_content_reports WHERE reported_user_id=:u)",
        "DELETE FROM tb_content_reports WHERE reported_user_id=:u",
        "UPDATE tb_content_reports SET reporter_id=null,details='' WHERE reporter_id=:u",
        """
        WITH reopened AS (
          UPDATE tb_content_reports SET reviewer_id=null,revision=revision+1,status='OPEN',
             reviewed_at=CURRENT_TIMESTAMP,moderator_note='Análise devolvida à fila após exclusão da conta responsável.'
          WHERE reviewer_id=:u AND status='REVIEWING'
          RETURNING id,revision,status,moderator_note
        )
        INSERT INTO tb_report_history(report_id,revision,status,note)
          SELECT id,revision,status,moderator_note FROM reopened
        """,
        "UPDATE tb_content_reports SET reviewer_id=null,revision=revision+1 WHERE reviewer_id=:u",
        "UPDATE tb_report_history SET actor_id=null WHERE actor_id=:u"
    };
}
