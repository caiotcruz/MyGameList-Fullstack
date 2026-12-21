package com.caiotcruz.mygamelist.controller;
import com.caiotcruz.mygamelist.service.*;
import com.caiotcruz.mygamelist.model.enums.MessagePolicy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController @RequestMapping("/safety")
public class SafetyController {
    private final ContentPolicy content;
 private final StaffAccess staff;
 private final CommunitySafety safety;private final ReportService reports;
 public SafetyController(CommunitySafety safety,ReportService reports, ContentPolicy content,StaffAccess staff){this.staff=staff;this.content=content;this.safety=safety;this.reports=reports;}
 public record Preferences(@NotNull MessagePolicy messagePolicy){}
 @GetMapping("/me") public Map<String,Object> me(){var role=safety.role();return Map.of("messagePolicy",safety.me().getMessagePolicy(),"role",role,"moderator",role!=StaffAccess.Role.USER,"showExplicit",content.enabled());}
 @PutMapping("/preferences") public void preferences(@RequestBody @Valid Preferences dto){safety.policy(dto.messagePolicy());}
 public record ContentPreference(@NotNull Boolean showExplicit) {}
 @PutMapping("/content") public void content(@RequestBody @Valid ContentPreference dto) {
     content.preference(safety.me().getId(),dto.showExplicit());
 }
 public enum Decision { AUTO, STANDARD, MATURE, EXPLICIT }
 public record Classification(@NotNull Decision rating) {}
 @PutMapping("/moderation/games/{rawgId}") public void classify(@PathVariable @Positive long rawgId,@RequestBody @Valid Classification dto) {
     safety.requireModerator();
     content.moderate(rawgId,dto.rating()==Decision.AUTO ? ContentClassifier.Rating.UNKNOWN :
         ContentClassifier.Rating.valueOf(dto.rating().name()),safety.me().getId());
 }
 @GetMapping("/blocks") public List<Map<String,Object>> blocks(){return safety.blocks();}
 @GetMapping("/relationship/{id}") public Map<String,Boolean> relationship(@PathVariable Long id){return Map.of("blockedByMe",safety.blocks().stream().anyMatch(u->((Number)u.get("id")).longValue()==id),"interactionAllowed",!safety.blocked(safety.me().getId(),id));}
 @PutMapping("/blocks/{id}") public void block(@PathVariable Long id){safety.block(id);}
 @DeleteMapping("/blocks/{id}") public void unblock(@PathVariable Long id){safety.unblock(id);}
 @PostMapping("/reports") public Map<String,Long> report(@RequestBody @Valid ReportService.Request dto){return Map.of("id",reports.submit(dto));}
 @GetMapping("/moderation/reports")
 public ReportService.QueuePage reports(@RequestParam(defaultValue="0") int page,
      @RequestParam(required=false) ReportService.Status status,
      @RequestParam(required=false) ReportService.Target type,
      @RequestParam(required=false) ReportService.Reason reason,
      @RequestParam(required=false) @Positive Long number,
      @RequestParam(defaultValue="false") boolean mine){
    return reports.list(page,status,type,reason,number,mine);
 }
 @GetMapping("/moderation/reports/{id}") public Map<String,Object> detail(@PathVariable long id){return reports.detail(id);}
 @PutMapping("/moderation/reports/{id}") public void review(@PathVariable long id,@RequestBody @Valid ReportService.Decision dto){reports.review(id,dto);}
 @GetMapping("/moderation/team") public List<StaffAccess.Member> team(@RequestParam(required=false) @Positive Long id){
    return staff.members(safety.me().getId(),id);
 }
 public record Grant(@NotNull StaffAccess.Role expected,@NotNull StaffAccess.Role role){}
 @PutMapping("/moderation/team/{id}") public void change(@PathVariable @Positive long id,@RequestBody @Valid Grant form){
    staff.change(safety.me().getId(),id,form.expected(),form.role());
 }
 @GetMapping("/moderation/team/log") public List<Map<String,Object>> log(){return staff.log(safety.me().getId());}
}
