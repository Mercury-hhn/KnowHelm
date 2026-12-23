package com.example.learning.modules.message;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.message.entity.DirectMessage;
import com.example.learning.common.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageController {

    private final DirectMessageService messageService;

    @PostMapping
    public ApiResponse<DirectMessage> send(@RequestBody Map<String, Object> body, Authentication auth) {
        Long receiverId = Long.valueOf(String.valueOf(body.get("receiverId")));
        String content = String.valueOf(body.get("content"));
        return ApiResponse.ok(messageService.send(SecurityUtils.currentUserId(auth), receiverId, content));
    }

    @GetMapping("/conversations")
    public ApiResponse<List<Map<String, Object>>> conversations(Authentication auth) {
        return ApiResponse.ok(messageService.listConversations(SecurityUtils.currentUserId(auth)));
    }

    @GetMapping("/contacts")
    public ApiResponse<List<Map<String, Object>>> contacts(
            @RequestParam(required = false) String keyword,
            Authentication auth) {
        return ApiResponse.ok(messageService.searchContacts(
            SecurityUtils.currentUserId(auth),
            SecurityUtils.isAdmin(auth),
            keyword
        ));
    }

    @GetMapping("/conversation/{peerId}")
    public ApiResponse<List<DirectMessage>> conversation(
            @PathVariable Long peerId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(defaultValue = "asc") String order,
            Authentication auth) {
        return ApiResponse.ok(messageService.listConversation(SecurityUtils.currentUserId(auth), peerId, page, size, order));
    }

    @PutMapping("/read/{peerId}")
    public ApiResponse<Void> markRead(@PathVariable Long peerId, Authentication auth) {
        messageService.markRead(SecurityUtils.currentUserId(auth), peerId);
        return ApiResponse.ok(null);
    }
}
