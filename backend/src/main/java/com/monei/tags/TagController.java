package com.monei.tags;

import com.monei.auth.CurrentUserProvider;
import com.monei.tags.dto.TagResponse;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint privado para listar y autocompletar etiquetas del usuario autenticado.
 */
@RestController
@RequestMapping("/api/v1/tags")
public class TagController {

    private final TagService tagService;
    private final CurrentUserProvider currentUserProvider;

    public TagController(TagService tagService, CurrentUserProvider currentUserProvider) {
        this.tagService = tagService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ResponseEntity<List<TagResponse>> listTags(
            @RequestParam(name = "q", required = false) String query) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(tagService.listTags(userId, query));
    }
}
