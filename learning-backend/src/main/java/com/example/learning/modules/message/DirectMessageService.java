package com.example.learning.modules.message;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.message.entity.DirectMessage;
import com.example.learning.modules.message.mapper.DirectMessageMapper;
import com.example.learning.modules.notification.NotificationMessage;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DirectMessageService {

    private static final int MAX_CONTENT_LENGTH = 2000;

    private final DirectMessageMapper messageMapper;
    private final NotificationService notificationService;
    private final UserService userService;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    public DirectMessage send(Long senderId, Long receiverId, String content) {
        if (receiverId == null || receiverId <= 0) {
            throw new BizException(400, "收件人无效");
        }
        if (Objects.equals(senderId, receiverId)) {
            throw new BizException(400, "不能给自己发送私信");
        }
        if (content == null || content.isBlank()) throw new BizException(400, "消息内容不能为空");
        String trimmed = content.trim();
        if (trimmed.length() > MAX_CONTENT_LENGTH) {
            throw new BizException(400, "私信内容长度不能超过 " + MAX_CONTENT_LENGTH + " 字");
        }
        if (userService != null && userService.findById(receiverId).isEmpty()) {
            throw new BizException(404, "收件人不存在");
        }
        DirectMessage msg = new DirectMessage();
        msg.setSenderId(senderId);
        msg.setReceiverId(receiverId);
        msg.setContent(trimmed);
        msg.setIsRead(false);
        msg.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(msg);

        // real-time push
        NotificationMessage notification = new NotificationMessage();
        notification.setType("MESSAGE");
        notification.setTitle("新私信");
        notification.setContent(trimmed.length() > 50 ? trimmed.substring(0, 50) + "..." : trimmed);
        notification.setRefId(senderId);
        notification.setLink("/messages");
        notification.setImportance(1);
        notificationService.pushToUser(receiverId, notification);
        return msg;
    }

    /**
     * P1-13: 受控私信联系人搜索。
     * 仅返回同班成员、所选课程教师、所授课程/班级学生及历史会话对象，不暴露邮箱和手机号。
     */
    public List<Map<String, Object>> searchContacts(Long userId, boolean isAdmin, String keyword) {
        if (userId == null) {
            return List.of();
        }
        Set<Long> candidateIds = new LinkedHashSet<>();
        if (jdbcTemplate != null) {
            try {
                if (isAdmin) {
                    String pattern = "%" + (keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT)) + "%";
                    candidateIds.addAll(jdbcTemplate.queryForList("""
                        SELECT id FROM users
                         WHERE id <> ?
                           AND (LOWER(COALESCE(nickname, '')) LIKE ? OR LOWER(COALESCE(username, '')) LIKE ?)
                         ORDER BY id ASC
                         LIMIT 50
                        """, Long.class, userId, pattern, pattern));
                } else {
                    // 1. 同班成员及班级教师
                    candidateIds.addAll(jdbcTemplate.queryForList("""
                        SELECT DISTINCT m2.user_id
                          FROM class_member m1
                          JOIN class_member m2 ON m1.class_id = m2.class_id
                         WHERE m1.user_id = ? AND m2.user_id <> ?
                        """, Long.class, userId, userId));
                    candidateIds.addAll(jdbcTemplate.queryForList("""
                        SELECT DISTINCT c.teacher_id
                          FROM class_member m
                          JOIN classroom c ON c.id = m.class_id
                         WHERE m.user_id = ? AND c.teacher_id IS NOT NULL AND c.teacher_id <> ?
                        """, Long.class, userId, userId));
                    // 2. 教师所教班级的学生
                    candidateIds.addAll(jdbcTemplate.queryForList("""
                        SELECT DISTINCT m.user_id
                          FROM classroom c
                          JOIN class_member m ON m.class_id = c.id
                         WHERE c.teacher_id = ? AND m.user_id <> ?
                        """, Long.class, userId, userId));
                    // 3. 所选课程的授课教师 & 教师所授课程的学生
                    candidateIds.addAll(jdbcTemplate.queryForList("""
                        SELECT DISTINCT c.teacher_id
                          FROM enroll e
                          JOIN course c ON c.id = e.course_id
                         WHERE e.user_id = ? AND c.teacher_id IS NOT NULL AND c.teacher_id <> ?
                        """, Long.class, userId, userId));
                    candidateIds.addAll(jdbcTemplate.queryForList("""
                        SELECT DISTINCT e.user_id
                          FROM course c
                          JOIN enroll e ON e.course_id = c.id
                         WHERE c.teacher_id = ? AND e.user_id <> ?
                        """, Long.class, userId, userId));
                }
            } catch (DataAccessException ignored) {
                // fallback to existing peers below
            }
        }
        List<Long> historyPeers = messageMapper.listConversationPeerIds(userId);
        if (historyPeers != null) {
            candidateIds.addAll(historyPeers);
        }
        candidateIds.remove(userId);
        if (candidateIds.isEmpty()) {
            return List.of();
        }
        List<User> users = userService.findByIds(candidateIds);
        String needle = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        return users.stream()
            .filter(u -> u != null && !Objects.equals(u.getId(), userId))
            .filter(u -> {
                if (needle.isEmpty()) return true;
                String nick = u.getNickname() == null ? "" : u.getNickname().toLowerCase(Locale.ROOT);
                String uname = u.getUsername() == null ? "" : u.getUsername().toLowerCase(Locale.ROOT);
                return nick.contains(needle) || uname.contains(needle) || String.valueOf(u.getId()).equals(needle);
            })
            .limit(30)
            .map(u -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", u.getId());
                item.put("nickname", u.getNickname() != null && !u.getNickname().isBlank() ? u.getNickname() : u.getUsername());
                item.put("username", u.getUsername());
                item.put("role", u.getRole());
                return item;
            })
            .toList();
    }

    public List<Map<String, Object>> listConversations(Long userId) {
        List<Long> peerIds = messageMapper.listConversationPeerIds(userId);
        if (peerIds.isEmpty()) return List.of();
        List<User> peers = userService.findByIds(Set.copyOf(peerIds));
        Map<Long, User> peerMap = peers.stream().collect(Collectors.toMap(User::getId, u -> u));

        return peerIds.stream().map(peerId -> {
            User peer = peerMap.get(peerId);
            Map<String, Object> conv = new java.util.LinkedHashMap<>();
            conv.put("peerId", peerId);
            conv.put("peerName", peer != null ? (peer.getNickname() != null ? peer.getNickname() : peer.getUsername()) : "用户#" + peerId);
            // last message
            List<DirectMessage> last = messageMapper.listConversationDescending(userId, peerId, 1, 0);
            conv.put("lastMessage", last.isEmpty() ? null : last.get(0).getContent());
            conv.put("lastTime", last.isEmpty() ? null : last.get(0).getCreatedAt());
            long unread = messageMapper.selectCount(new LambdaQueryWrapper<DirectMessage>()
                .eq(DirectMessage::getSenderId, peerId)
                .eq(DirectMessage::getReceiverId, userId)
                .eq(DirectMessage::getIsRead, false));
            conv.put("unread", unread);
            return conv;
        }).collect(Collectors.toList());
    }

    public List<DirectMessage> listConversation(Long userId, Long peerId, int page, int size) {
        return listConversation(userId, peerId, page, size, "asc");
    }

    public List<DirectMessage> listConversation(Long userId, Long peerId, int page, int size, String order) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BizException(400, "消息分页参数无效");
        }
        if (!"asc".equals(order) && !"desc".equals(order)) {
            throw new BizException(400, "消息排序参数无效");
        }
        long offset = ((long) page - 1) * size;
        return "desc".equals(order)
            ? messageMapper.listConversationDescending(userId, peerId, size, offset)
            : messageMapper.listConversation(userId, peerId, size, offset);
    }

    public void markRead(Long userId, Long peerId) {
        messageMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<DirectMessage>()
            .eq(DirectMessage::getSenderId, peerId)
            .eq(DirectMessage::getReceiverId, userId)
            .set(DirectMessage::getIsRead, true));
    }
}
