package com.caiotcruz.mygamelist.service;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import jakarta.validation.constraints.*;
import java.util.*;
@Service
public class ReportService {
 public enum Target { USER, ACTIVITY, COMMENT, REVIEW, MESSAGE, CUSTOM_LIST, LIST_COMMENT }
 public enum Reason { SPAM, HARASSMENT, HATE, INAPPROPRIATE, UNTAGGED_SPOILER, OTHER }
 public enum Status { OPEN, REVIEWING, RESOLVED, DISMISSED }
 public record Request(@NotNull Target targetType,@NotNull @Positive Long targetId,@NotNull Reason reason,@NotNull @Size(max=2000) String details){}
 public record Decision(@NotNull @PositiveOrZero Long revision,@NotNull Status status,@NotBlank @Size(max=2000) String note){}
 private final JdbcTemplate db;private final CommunitySafety safety;private final UserLocks locks;
 public ReportService(JdbcTemplate db,CommunitySafety safety,UserLocks locks){this.db=db;this.safety=safety;this.locks=locks;}
 @Transactional public long submit(Request request){
  if(request.reason()==Reason.UNTAGGED_SPOILER && request.targetType()!=Target.MESSAGE && request.targetType()!=Target.ACTIVITY)
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
  long reporter=safety.me().getId();locks.lock(reporter);
  var previous=db.queryForList("SELECT id FROM tb_content_reports WHERE reporter_id=? AND target_type=? AND target_id=?",Long.class,reporter,request.targetType().name(),request.targetId());
  if(!previous.isEmpty())return previous.get(0);
  if(db.queryForObject("SELECT COUNT(*) FROM tb_content_reports WHERE reporter_id=? AND created_at>CURRENT_TIMESTAMP-INTERVAL '1 hour'",Long.class,reporter)>=5)
   throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Limite de denúncias atingido. Aguarde uma hora.");
  List<Map<String,Object>> rows;
  if(request.targetType()==Target.MESSAGE){
   rows=db.queryForList("SELECT m.sender_id AS owner,m.content AS text FROM tb_messages m JOIN tb_conversations c ON c.id=m.conversation_id WHERE m.id=? AND (c.user_a_id=? OR c.user_b_id=?)",request.targetId(),reporter,reporter);
  }else{
   String sql=switch(request.targetType()){
    case CUSTOM_LIST -> "SELECT owner_id AS owner,concat(title, ' ', description) AS text FROM tb_custom_lists WHERE id=? AND published";
    case LIST_COMMENT -> "SELECT c.user_id AS owner,c.body AS text,l.owner_id AS author FROM tb_custom_comments c JOIN tb_custom_lists l ON l.id=c.list_id WHERE c.id=? AND l.published";
    case USER -> "SELECT id AS owner,name AS text FROM tb_users WHERE id=?";
    case ACTIVITY -> "SELECT a.user_id AS owner,a.detail AS text FROM tb_activities a WHERE a.id=? AND a.is_private=false AND ((a.type='POST' AND a.game_id IS NULL) OR EXISTS (SELECT 1 FROM tb_user_game_list e WHERE e.user_id=a.user_id AND e.game_id=a.game_id AND e.is_hidden=false))";
    case COMMENT -> "SELECT c.user_id AS owner,c.text FROM tb_comments c JOIN tb_activities a ON a.id=c.activity_id WHERE c.id=? AND a.is_private=false AND ((a.type='POST' AND a.game_id IS NULL) OR EXISTS (SELECT 1 FROM tb_user_game_list e WHERE e.user_id=a.user_id AND e.game_id=a.game_id AND e.is_hidden=false))";
    case REVIEW -> "SELECT user_id AS owner,review AS text FROM tb_user_game_list WHERE id=? AND is_hidden=false AND review IS NOT NULL AND LENGTH(review)>0";
    default -> throw new IllegalArgumentException();
   };rows=db.queryForList(sql,request.targetId());
  }
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Conteúdo não encontrado.");
  long owner=((Number)rows.get(0).get("owner")).longValue();
  if(request.targetType()==Target.LIST_COMMENT || request.targetType()==Target.CUSTOM_LIST){
   safety.requireVisible(reporter,owner);
   if(request.targetType()==Target.LIST_COMMENT){
    long author=((Number)rows.get(0).get("author")).longValue();
    safety.requireVisible(reporter,author);
    safety.requireVisible(author,owner);
   }
  }
  if(owner==reporter)throw new IllegalArgumentException("Você não pode denunciar seu próprio conteúdo.");
  String snapshot=Objects.toString(rows.get(0).get("text"),"");snapshot=snapshot.substring(0,Math.min(snapshot.length(),2000));
  return db.queryForObject("INSERT INTO tb_content_reports(reporter_id,reported_user_id,target_type,target_id,reason,details,snapshot,status,created_at) VALUES(?,?,?,?,?,?,?,'OPEN',CURRENT_TIMESTAMP) RETURNING id",Long.class,reporter,owner,request.targetType().name(),request.targetId(),request.reason().name(),request.details().trim(),snapshot);
 }
public record QueuePage(List<Map<String,Object>> items,Map<String,Long> counts,long total) {}
 private static final String SUMMARY="""
     SELECT COALESCE(r.reporter_id=?,false) AS submitted_by_me,r.id,r.target_type,r.target_id,r.reason,r.status,r.created_at,r.revision,
            r.reported_user_id,u.name AS reported,v.name AS reviewer,r.reviewer_id
     FROM tb_content_reports r JOIN tb_users u ON u.id=r.reported_user_id
     LEFT JOIN tb_users v ON v.id=r.reviewer_id
     """;

 public QueuePage list(int page,Status status,Target type,Reason reason,Long number,boolean mine) {
  safety.requireModerator();
  if(page<0 || page>100000) throw new IllegalArgumentException("Página inválida.");
  var where=new StringBuilder(" WHERE r.reported_user_id<>?");
  long actor=safety.me().getId();
  var params=new ArrayList<Object>(List.of(actor));
  if(type!=null){where.append(" AND r.target_type=?");params.add(type.name());}
  if(reason!=null){where.append(" AND r.reason=?");params.add(reason.name());}
  if(number!=null){where.append(" AND r.id=?");params.add(number);}
  if(mine){where.append(" AND r.reviewer_id=?");params.add(actor);}
  var counts=new LinkedHashMap<String,Long>();
  for(var item:Status.values())counts.put(item.name(),0L);
  db.query("SELECT r.status,count(*) FROM tb_content_reports r"+where+" GROUP BY r.status",
    (org.springframework.jdbc.core.RowCallbackHandler) rs->{counts.put(rs.getString(1),rs.getLong(2));},params.toArray());
  if(status!=null){where.append(" AND r.status=?");params.add(status.name());}
  params.add(0,actor);
  params.add(page*15);
  var items=db.queryForList(SUMMARY+where+" ORDER BY r.created_at DESC,r.id DESC LIMIT 15 OFFSET ?",params.toArray());
  return new QueuePage(items,counts,status==null?counts.values().stream().mapToLong(Long::longValue).sum():counts.get(status.name()));
 }

 private ResponseStatusException missing(){return new ResponseStatusException(HttpStatus.NOT_FOUND,"Denúncia indisponível.");}

 public Map<String,Object> detail(long id){
  safety.requireModerator();
  long actor=safety.me().getId();
  var row=db.queryForList("""
    SELECT COALESCE(r.reporter_id=?,false) AS submitted_by_me,r.id,r.details,r.snapshot,r.revision,r.status,r.target_type,r.target_id,r.reason,r.created_at,
           r.reported_user_id,u.name AS reported,v.name AS reviewer,r.reviewer_id
    FROM tb_content_reports r JOIN tb_users u ON u.id=r.reported_user_id
    LEFT JOIN tb_users v ON v.id=r.reviewer_id
    WHERE r.id=? AND r.reported_user_id<>?
    """,actor,id,actor).stream().findFirst().orElseThrow(this::missing);
  // The reporter may track the case, but must not read private reviewer notes.
  if(Boolean.TRUE.equals(row.get("submitted_by_me"))){
   row.put("history",List.of());
   return row;
  }
  row.put("history",db.queryForList("""
    SELECT h.revision,h.status,h.note,h.created_at,u.name AS reviewer FROM tb_report_history h
    LEFT JOIN tb_users u ON u.id=h.actor_id WHERE h.report_id=? ORDER BY h.revision DESC
    """,id));
  return row;
 }

 @Transactional public void review(long id,Decision decision){
  safety.requireModerator();
  long actor=safety.me().getId();
  locks.lock(actor);
  safety.requireModerator();
  var row=db.queryForList("""
    SELECT status,revision,reviewer_id FROM tb_content_reports
    WHERE id=? AND reported_user_id<>? AND reporter_id IS DISTINCT FROM ? FOR UPDATE
    """,id,actor,actor).stream().findFirst().orElseThrow(this::missing);
  long revision=((Number)row.get("revision")).longValue();
  if(revision!=decision.revision()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Outro revisor atualizou a denúncia.");
  Status current=Status.valueOf((String)row.get("status"));
  boolean manager=safety.role()!=StaffAccess.Role.MODERATOR;
  if(current==Status.REVIEWING && row.get("reviewer_id")!=null && !Objects.equals(row.get("reviewer_id"),actor) && !manager)
    throw new ResponseStatusException(HttpStatus.CONFLICT,"Outro moderador está analisando esta denúncia.");
  boolean valid=switch(current){
    case OPEN -> decision.status()==Status.REVIEWING;
    case REVIEWING -> decision.status()!=Status.REVIEWING || manager;
    case RESOLVED,DISMISSED -> manager && decision.status()==Status.OPEN;
  };
  if(!valid) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Mudança de status não permitida.");
  String note=decision.note().strip();
  db.update("""
    UPDATE tb_content_reports SET status=?,moderator_note=?,reviewer_id=?,reviewed_at=CURRENT_TIMESTAMP,
        revision=revision+1 WHERE id=?
    """,decision.status().name(),note,decision.status()==Status.OPEN?null:actor,id);
  db.update("INSERT INTO tb_report_history(report_id,revision,actor_id,status,note) VALUES (?,?,?,?,?)",
    id,revision+1,actor,decision.status().name(),note);
 }
}
