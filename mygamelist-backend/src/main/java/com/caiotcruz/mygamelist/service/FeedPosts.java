package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.model.Activity;
import com.caiotcruz.mygamelist.model.enums.ActivityType;
import com.caiotcruz.mygamelist.repository.ActivityRepository;
import com.caiotcruz.mygamelist.repository.UserGameListRepository;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;

@Service
@lombok.RequiredArgsConstructor
public class FeedPosts {
    private final com.caiotcruz.mygamelist.service.ContentPolicy content;
    private final CommunitySafety safety;
    private final ActivityRepository activities;
    private final UserGameListRepository library;
    private final UserLocks locks;

    public record Draft(@NotBlank @Size(max=5000) String text, Boolean spoiler, @Positive Long gameId, Boolean sensitive) {}

    @Transactional
    public Long create(Draft draft) {
        var author = safety.me();
        locks.lock(author.getId());
        var post = new Activity();
        post.setUser(author);
        post.setType(ActivityType.POST);
        post.setGroupId(UUID.randomUUID().toString());
        if (draft.gameId() != null) {
            var entry = library.findByUserIdAndGameId(author.getId(), draft.gameId())
                    .filter(e -> !e.isHidden())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Escolha um jogo público da sua biblioteca."));
            content.requireAllowed(entry.getGame().getRawgId());
            post.setGame(entry.getGame());
        }
        setText(post, draft);
        return activities.save(post).getId();
    }

    private Activity owned(Long id) {
        var author = safety.me();
        locks.lock(author.getId());
        var post = activities.findById(id)
                .filter(a -> a.getType() == ActivityType.POST && a.getUser().getId().equals(author.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Publicação indisponível."));
        safety.requirePublicActivity(id);
        return post;
    }

    @Transactional
    public void edit(Long id, Draft draft) {
        var post = owned(id);
        if (!java.util.Objects.equals(draft.gameId(), post.getGame()==null ? null : post.getGame().getId()))
            throw new IllegalArgumentException("O jogo de uma publicação não pode ser trocado.");
        setText(post, draft);
    }

    private void setText(Activity post, Draft draft) {
        post.setDetail(draft.text().strip());
        post.setSensitive(Boolean.TRUE.equals(draft.sensitive()));
        post.setSpoiler(Boolean.TRUE.equals(draft.spoiler()));
    }

    @Transactional
    public void remove(Long id) {
        var post = owned(id);
        // Preserve references used by moderation and interactions, but erase the post body.
        post.setPrivateEntry(true);
        post.setDetail(null);
    }
}
