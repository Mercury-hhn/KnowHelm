package com.example.learning.modules.teachingwrite;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/teaching-writes")
@PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
public class TeachingWriteController {
    private final TeachingWriteService service;

    public TeachingWriteController(TeachingWriteService service) {
        this.service = service;
    }

    @GetMapping("/{requestKey}")
    public ApiResponse<TeachingWriteService.ReceiptView> get(@PathVariable String requestKey,
                                                           Authentication authentication) {
        return ApiResponse.ok(service.lookup(SecurityUtils.currentUserId(authentication),
            SecurityUtils.isAdmin(authentication), requestKey));
    }
}
