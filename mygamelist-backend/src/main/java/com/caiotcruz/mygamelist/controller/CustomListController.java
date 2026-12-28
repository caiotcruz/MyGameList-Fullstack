package com.caiotcruz.mygamelist.controller;

import com.caiotcruz.mygamelist.service.CustomLists;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/lists")
@lombok.RequiredArgsConstructor
public class CustomListController {
    private final CustomLists lists;

    @GetMapping
    public List<CustomLists.Card> cards(@RequestParam(required=false) Long profile,
                                        @RequestParam(required=false) Long game) {
        return lists.cards(profile,game);
    }

    @GetMapping("/{id}")
    public CustomLists.Detail detail(@PathVariable long id) { return lists.detail(id); }

    @PostMapping
    public long create(@Valid @RequestBody CustomLists.Form form, @RequestParam(required=false) @Positive Long game) {
        return lists.create(form,game);
    }

    @PutMapping("/{id}")
    public void edit(@PathVariable long id,@Valid @RequestBody CustomLists.Form form) { lists.edit(id,form); }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id,@RequestParam long revision) { lists.delete(id,revision); }

    @PutMapping("/{id}/games/{game}")
    public void add(@PathVariable long id,@PathVariable @Positive long game) { lists.add(id,game); }

    @DeleteMapping("/{id}/games/{game}")
    public void remove(@PathVariable long id,@PathVariable long game) { lists.remove(id,game); }

    @PutMapping("/{id}/order")
    public void reorder(@PathVariable long id,@Valid @RequestBody CustomLists.Order order) { lists.reorder(id,order); }

    @PutMapping("/{id}/like")
    public void like(@PathVariable long id,@RequestParam boolean liked) { lists.like(id,liked); }

    @PostMapping("/{id}/share")
    public long share(@PathVariable long id,@Valid @RequestBody CustomLists.Share form) {
        return lists.share(id,form);
    }

    @PostMapping("/{id}/comments")
    public void comment(@PathVariable long id,@Valid @RequestBody CustomLists.Comment comment) { lists.comment(id,comment); }

    @GetMapping("/{id}/comments")
    public List<CustomLists.Note> older(@PathVariable long id,@RequestParam long before) { return lists.older(id,before); }

    @DeleteMapping("/{id}/comments/{comment}")
    public void deleteComment(@PathVariable long id,@PathVariable long comment) { lists.deleteComment(id,comment); }
}
