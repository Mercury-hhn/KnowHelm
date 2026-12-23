package com.example.learning.auth.controller;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.ProfileAvatarService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/** Only the authenticated account can bind or read its private picture. */
@RestController
@RequestMapping("/api/auth/profile/avatar")
public class ProfileAvatarController {
    private final ProfileAvatarService avatars;

    public ProfileAvatarController(ProfileAvatarService avatars) {
        this.avatars = avatars;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<User> upload(@RequestParam(value = "file", required = false) MultipartFile file,
                                    @RequestParam("expectedAvatar") String expectedAvatar,
                                    HttpServletRequest request, Authentication authentication) {
        if (request.getParameterMap().keySet().stream().anyMatch(key -> !"expectedAvatar".equals(key))
            || request.getParameterValues("expectedAvatar").length != 1
            || !(request instanceof MultipartHttpServletRequest multipart)
            || multipart.getMultiFileMap().size() != 1
            || multipart.getFiles("file").size() != 1) {
            throw new BizException(400, "头像请求仅接受文件和当前头像引用");
        }
        return ApiResponse.ok(avatars.save(SecurityUtils.currentUserId(authentication), file, expectedAvatar));
    }

    @GetMapping
    public ResponseEntity<ByteArrayResource> read(HttpServletRequest request, Authentication authentication) {
        if (!request.getParameterMap().isEmpty()) {
            throw new BizException(400, "头像读取不接受用户或文件参数");
        }
        try {
            byte[] picture = avatars.read(SecurityUtils.currentUserId(authentication));
            return ResponseEntity.ok().header("Cache-Control", "private, no-store")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.IMAGE_PNG).body(new ByteArrayResource(picture));
        } catch (BizException ex) {
            if (ex.getCode() != 404) throw ex;
            return ResponseEntity.notFound().header("Cache-Control", "private, no-store")
                .header("X-Content-Type-Options", "nosniff").build();
        }
    }
}
