package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.dto.UserProfileDTO;
import com.caiotcruz.mygamelist.service.AvatarService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.caiotcruz.mygamelist.dto.PublicUserDTO;
import jakarta.validation.Valid;
import com.caiotcruz.mygamelist.model.User;
import com.caiotcruz.mygamelist.repository.UserRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;

@RestController
@RequestMapping("/users")
public class UserController {
    private final com.caiotcruz.mygamelist.service.UserLocks locks;

    private final com.caiotcruz.mygamelist.service.CommunitySafety safety;


    private final UserRepository userRepository;
    private final AvatarService avatars;

    @GetMapping(value="/avatars/{revision}",produces="image/jpeg")
    public ResponseEntity<byte[]> avatar(@PathVariable java.util.UUID revision,@AuthenticationPrincipal User viewer){
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
            .header("X-Content-Type-Options","nosniff")
            .header("Content-Disposition","inline; filename=avatar.jpg")
            .contentType(org.springframework.http.MediaType.IMAGE_JPEG)
            .body(avatars.load(revision,viewer.getId()));
    }

    public UserController(UserRepository userRepository, com.caiotcruz.mygamelist.service.CommunitySafety safety, com.caiotcruz.mygamelist.service.UserLocks locks, AvatarService avatars) {
        this.avatars=avatars;
        this.locks = locks;
        this.safety = safety;
        this.userRepository = userRepository;
    }
    @GetMapping("/{id}")
    public ResponseEntity<PublicUserDTO> getUserById(@PathVariable Long id) {
        safety.requireProfile(id);
        Optional<User> user = userRepository.findById(id);

        return user.map(PublicUserDTO::from).map(ResponseEntity::ok)
                   .orElse(ResponseEntity.notFound().build());
    }

    @org.springframework.transaction.annotation.Transactional
    @PutMapping("/me")
    public ResponseEntity<PublicUserDTO> updateMyProfile(@Valid @RequestBody UserProfileDTO dto) {
        User principal=(User)SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        locks.lock(principal.getId());
        User user=userRepository.findById(principal.getId()).orElseThrow();

        if (dto.name() != null && !dto.name().isBlank()) {
            user.setName(dto.name());
        }

        if (dto.theme() != null) user.setTheme(dto.theme());
        if (dto.displayedPlatforms() != null) {
            var selected = java.util.EnumSet.noneOf(com.caiotcruz.mygamelist.model.enums.GamePlatform.class);
            selected.addAll(dto.displayedPlatforms());
            user.setDisplayedPlatforms(selected);
        }

        if (dto.bio() != null) {
            user.setBio(dto.bio());
        }

        if (dto.rotatingAvatar() != null) {
            user.setRotatingAvatar(dto.rotatingAvatar());
        }

        avatars.update(user,dto.profilePicture());

        User updatedUser = userRepository.save(user);

        return ResponseEntity.ok(PublicUserDTO.from(updatedUser));
    }
}
