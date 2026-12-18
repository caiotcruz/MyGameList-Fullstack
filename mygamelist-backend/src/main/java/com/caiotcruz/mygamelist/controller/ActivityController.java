package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.dto.*;
import com.caiotcruz.mygamelist.service.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/community/activities")
@lombok.RequiredArgsConstructor
public class ActivityController {
    private final ActivityService activityService;
    private final SocialService socialService;
    private final FeedService feedService;
    private final FeedPosts posts;

    @GetMapping
    public FeedPageDTO getMyFeed(@RequestParam(required=false) Long before,
            @RequestParam(defaultValue="ALL") FeedService.Scope scope,
            @RequestParam(defaultValue="ALL") FeedService.Kind kind,
            @RequestParam(defaultValue="false") boolean hideSpoilers) {
        return feedService.page(activityService.getAuthenticatedUser(), before, scope, kind, hideSpoilers);
    }

    @PostMapping("/posts")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Long publish(@RequestBody @Valid FeedPosts.Draft draft) {
        return posts.create(draft);
    }

    @PutMapping("/posts/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void edit(@PathVariable Long id, @RequestBody @Valid FeedPosts.Draft draft) {
        posts.edit(id, draft);
    }

    @DeleteMapping("/posts/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        posts.remove(id);
    }

    @PostMapping("/{id}/like")
    public ResponseEntity<Boolean> toggleLike(@PathVariable Long id) {
        return ResponseEntity.ok(socialService.toggleLike(id));
    }

    @PostMapping("/{id}/comments")
    public ResponseEntity<CommentDTO> addComment(@PathVariable Long id, @Valid @RequestBody CreateCommentDTO dto) {
        return ResponseEntity.ok(socialService.addComment(id, dto));
    }

    @DeleteMapping("/{activityId}/comments/{commentId}")
    public ResponseEntity<Void> removeComment(@PathVariable Long activityId, @PathVariable Long commentId) {
        socialService.removeComment(activityId, commentId);
        return ResponseEntity.noContent().build();
    }

}
