package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.FeedPageDTO;
import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.repository.ActivityRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class FeedService {
    private final CommunitySafety safety;

    private static final int PAGE_SIZE = 20;
    private final ActivityRepository activities;
    private final ActivityGroupingService grouping;
    public FeedService(ActivityRepository activities, ActivityGroupingService grouping, CommunitySafety safety) {
        this.safety = safety;
        this.activities = activities;
        this.grouping = grouping;
    }

    public enum Scope { ALL, MINE, FOLLOWING, FRIENDS }
    public enum Kind { ALL, POST, REVIEWED, RATED, CHANGED_STATUS, ADDED_TO_LIST }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public FeedPageDTO page(User user, Long before, Scope scope, Kind kind, boolean hideSpoilers) {
        if (before != null && before <= 0) throw new IllegalArgumentException("Cursor inválido");
        var candidates = activities.findFeedGroups(user.getId(), before == null ? Long.MAX_VALUE : before, PAGE_SIZE + 1, scope.name(), kind.name(), hideSpoilers);
        if (candidates.isEmpty()) return new FeedPageDTO(List.of(), null, false);
        boolean hasMore = candidates.size() > PAGE_SIZE;
        var selected = candidates.subList(0, Math.min(PAGE_SIZE, candidates.size()));
        var keys = selected.stream().map(ActivityRepository.FeedGroup::getGroupKey).toList();
        var titles = new java.util.HashMap<Long,String>();
        for(var group:selected) {
            if(group.getListTitle()!=null) titles.put(group.getAnchorId(),group.getListTitle());
        }
        var events = activities.findVisibleGroupEvents(user.getId(), keys);
        var hidden=safety.hiddenIds(user.getId());
        var items = grouping.groupAndMap(events, user.getId()).stream().map(a -> new com.caiotcruz.mygamelist.dto.GroupedActivityDTO(a.id(),a.timestamp(),a.user(),a.game(),a.types(),a.statusDetail(),a.ratingValue(),a.reviewText(),a.reviewSpoiler(),a.likesCount(),a.likedByMe(),a.comments().stream().filter(c -> !hidden.contains(c.user().id())).toList(),a.platform(),a.sensitive(),a.customListId(),titles.get(a.id()))).toList();
        Long nextCursor = hasMore ? selected.get(selected.size() - 1).getAnchorId() : null;
        return new FeedPageDTO(items, nextCursor, hasMore);
    }
}
