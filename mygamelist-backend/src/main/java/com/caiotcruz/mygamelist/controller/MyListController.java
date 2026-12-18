package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.dto.AddGameDTO;
import com.caiotcruz.mygamelist.dto.UserGameDTO;
import jakarta.validation.Valid;
import com.caiotcruz.mygamelist.model.UserGameList;
import com.caiotcruz.mygamelist.service.UserGameListService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/my-games")
public class MyListController {
    private final com.caiotcruz.mygamelist.service.ContentPolicy content;

    private final UserGameListService listService;

    public MyListController(UserGameListService listService, com.caiotcruz.mygamelist.service.ContentPolicy content) {
        this.content=content;
        this.listService = listService;
    }

    @PostMapping
    public UserGameDTO addGame(@Valid @RequestBody AddGameDTO dto) {
        return UserGameDTO.from(listService.addGameToList(dto));
    }

    @GetMapping
    public List<UserGameDTO> getMyList() {
        return content.visible(listService.getMyList(), e->e.getGame().getRawgId()).stream().map(UserGameDTO::from).toList();
    }

    @DeleteMapping("/{id}")
    public void deleteGame(@PathVariable Long id) {
        listService.removeItem(id);
    }
}