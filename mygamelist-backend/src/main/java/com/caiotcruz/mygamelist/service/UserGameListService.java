package com.caiotcruz.mygamelist.service;

import com.caiotcruz.mygamelist.dto.AddGameDTO;
import com.caiotcruz.mygamelist.model.Activity;
import com.caiotcruz.mygamelist.model.Game;
import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.model.UserGameList;
import com.caiotcruz.mygamelist.model.enums.ActivityType;
import com.caiotcruz.mygamelist.model.enums.ExperienceSource;
import com.caiotcruz.mygamelist.model.enums.GameStatus;
import com.caiotcruz.mygamelist.repository.ActivityRepository;
import com.caiotcruz.mygamelist.repository.UserGameListRepository;
import com.caiotcruz.mygamelist.repository.UserRepository;
import com.caiotcruz.mygamelist.repository.ReviewVoteRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class UserGameListService {
    private final UserLocks locks;


    private final UserGameListRepository listRepository;
    private final GameService gameService;
    private final UserRepository userRepository;
    private final ActivityRepository activityRepository;
    private final LevelService levelService;
    private final ReviewVoteRepository reviewVoteRepository;

    public UserGameListService(UserGameListRepository listRepository, GameService gameService, UserRepository userRepository, ActivityRepository activityRepository, LevelService levelService, ReviewVoteRepository reviewVoteRepository, UserLocks locks) {
        this.locks = locks;
        this.listRepository = listRepository;
        this.gameService = gameService;
        this.userRepository = userRepository;
        this.activityRepository = activityRepository;
        this.levelService = levelService;
        this.reviewVoteRepository = reviewVoteRepository;
    }
    
    @Transactional
    public UserGameList addGameToList(AddGameDTO dto) {
        User user = getAuthenticatedUser();
        locks.lock(user.getId());
        Game game = gameService.getGameContent(dto.rawgId());

        UserGameList item = listRepository.findByUserAndGame(user, game)
                .orElse(new UserGameList());

        boolean isNew = item.getId() == null;
        boolean wasHidden = item.isHidden();

        GameStatus oldStatus = item.getStatus();
        Integer oldScore = item.getScore();
        String oldReview = item.getReview();

        if (isNew) {
            item.setUser(user);
            item.setGame(game);
            item.setStatus(GameStatus.PLAN_TO_PLAY);
        }

        // Preserve unchanged legacy records if upstream metadata changes.
        if(dto.platform()!=null && (isNew || dto.platform()!=item.getPlatform()))
            gameService.validatePlatform(dto.rawgId(),dto.platform());
        handleFavoriteConstraint(user, item, dto.isFavorite());
        updateFields(item, dto);

        item.setUpdatedAt(LocalDateTime.now());
        UserGameList savedItem = listRepository.save(item);

        if (item.isHidden()) {
            // Retire previous public snapshots permanently, including after making the entry public again.
            activityRepository.makePrivate(user.getId(), game.getId());
        } else if (wasHidden && !isNew) {
            // Retire any legacy rows before the new group is inserted. The modifying query
            // flushes the visibility change and both operations commit together.
            activityRepository.makePrivate(user.getId(), game.getId());
            var snapshot = new AddGameDTO(dto.rawgId(), item.getStatus(), item.getScore(),
                    item.getReview(), null, item.isSpoiler(), false, item.getPlatform(), true);
            createActivities(user, game, true, snapshot, null, null, null, item.getPlatform());
            activityRepository.flush();
        } else {
            createActivities(user, game, isNew, dto, oldStatus, oldScore, oldReview, item.getPlatform());
        }
        applyExperienceChanges(user, oldStatus, item.getStatus(), oldReview, item.getReview());

        return savedItem;
    }

    // Called inside the Steam snapshot transaction. No activity or review events.
    @Transactional
    public boolean importSteam(Long owner, Game game, boolean perfect) {
        locks.lock(owner);
        User user = userRepository.findById(owner).orElseThrow();
        if (listRepository.findByUserAndGame(user, game).isPresent()) return false;
        UserGameList item = new UserGameList();
        item.setUser(user);
        item.setGame(game);
        item.setPlatform(com.caiotcruz.mygamelist.model.enums.GamePlatform.STEAM);
        item.setStatus(perfect ? GameStatus.PLATINUM : GameStatus.PLAN_TO_PLAY);
        listRepository.save(item);
        applyExperienceChanges(user, null, item.getStatus(), null, null);
        return true;
    }

    public List<UserGameList> getMyList() {
        User user = getAuthenticatedUser();
        return listRepository.findByUser(user);
    }

    @Transactional
    public void removeItem(Long listId) {
        User user = getAuthenticatedUser();
        locks.lock(user.getId());

        UserGameList item = listRepository.findById(listId)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Item não encontrado"));

        if (!item.getUser().getId().equals(user.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,"Você não tem permissão para deletar este item.");
        }

        applyExperienceChanges(user, item.getStatus(), null, item.getReview(), null);

        activityRepository.makePrivate(user.getId(), item.getGame().getId());
        reviewVoteRepository.deleteByReview(item);
        if (item.isHidden()) listRepository.preserveHiddenOnRemoval(user.getId(), item.getGame().getId());
        listRepository.delete(item);
    }

    private void applyExperienceChanges(User user, GameStatus oldStatus, GameStatus newStatus,
                                        String oldReview, String newReview) {
        int oldTierExp = tierExperienceFor(oldStatus);
        int newTierExp = tierExperienceFor(newStatus);
        int delta = newTierExp - oldTierExp;

        if (delta != 0) {
            levelService.applyDelta(user, delta);
        }

        boolean hadReview = oldReview != null && !oldReview.isBlank();
        boolean hasReview = newReview != null && !newReview.isBlank();

        if (!hadReview && hasReview) {
            levelService.grant(user, ExperienceSource.REVIEW_WRITTEN);
        } else if (hadReview && !hasReview) {
            levelService.revoke(user, ExperienceSource.REVIEW_WRITTEN);
        }
    }

    private int tierExperienceFor(GameStatus status) {
        if (status == null) return 0;

        int total = ExperienceSource.GAME_ADDED.getAmount();

        boolean completed = status == GameStatus.COMPLETED || status == GameStatus.PLATINUM;
        if (completed) {
            total += ExperienceSource.GAME_COMPLETED.getAmount();
        }

        if (status == GameStatus.PLATINUM) {
            total += ExperienceSource.GAME_PLATINUM.getAmount();
        }

        return total;
    }

    private User getAuthenticatedUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return (User) userRepository.findByEmail(email);
    }

    private void updateFields(UserGameList item, AddGameDTO dto) {
        if (dto.isHidden() != null) item.setHidden(dto.isHidden());
        // Explicit presence flag allows clearing to null without losing data on favorite-only updates.
        if (Boolean.TRUE.equals(dto.updatePlatform()) || dto.platform() != null) item.setPlatform(dto.platform());
        if (dto.isFavorite() != null) item.setFavorite(dto.isFavorite());
        if (dto.status() != null) item.setStatus(dto.status());
        if (dto.score() != null) item.setScore(dto.score());
        if (dto.review() != null) item.setReview(dto.review());
        if (dto.isSpoiler() != null) item.setSpoiler(dto.isSpoiler());
    }

    private void handleFavoriteConstraint(User user, UserGameList item, Boolean isFavorite) {
        if (Boolean.TRUE.equals(isFavorite)) {
            listRepository.findByUserAndIsFavoriteTrue(user).ifPresent(existingFav -> {
                if (!existingFav.getId().equals(item.getId())) {
                    existingFav.setFavorite(false);
                    listRepository.saveAndFlush(existingFav);
                }
            });
        }
    }

    private void createActivities(User user, Game game, boolean isNew, AddGameDTO dto, 
                                GameStatus oldStatus, Integer oldScore, String oldReview, com.caiotcruz.mygamelist.model.enums.GamePlatform platform) {
        String groupId = java.util.UUID.randomUUID().toString();
        boolean isSpoiler = Boolean.TRUE.equals(dto.isSpoiler());

        if (isNew) {
            createActivity(user, game, ActivityType.ADDED_TO_LIST, null, groupId, isSpoiler, platform);
        } 

        boolean statusMudou = dto.status() != null && oldStatus != dto.status();
        if (statusMudou) {
            createActivity(user, game, ActivityType.CHANGED_STATUS, dto.status().toString(), groupId, isSpoiler, platform);
        }

        if (dto.score() != null && dto.score() > 0) {
            boolean notaMudou = !dto.score().equals(oldScore);
            if (notaMudou) {
                createActivity(user, game, ActivityType.RATED, String.valueOf(dto.score()), groupId, isSpoiler, platform);
            }
        }

        if (dto.review() != null && !dto.review().isEmpty() && !dto.review().equals(oldReview)) {
            createActivity(user, game, ActivityType.REVIEWED, dto.review(), groupId, isSpoiler, platform);
        }
    }

    private void createActivity(User user, Game game, ActivityType type, String detail, String groupId, boolean spoiler, com.caiotcruz.mygamelist.model.enums.GamePlatform platform) {
        Activity activity = new Activity();
        activity.setUser(user);
        activity.setGame(game);
        activity.setType(type);
        activity.setDetail(detail);
        activity.setGroupId(groupId);
        activity.setSpoiler(spoiler);
        activity.setPlatform(platform);
        activityRepository.save(activity);
    }
}
