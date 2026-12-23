package com.example.learning.common.pagination;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

/**
 * 游标分页工具类。
 * 提供游标编码/解码、分页结果构建等功能。
 */
public final class CursorUtils {

    private CursorUtils() {}

    /**
     * 将ID编码为游标字符串。
     */
    public static String encode(Long id) {
        if (id == null) {
            return null;
        }
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(String.valueOf(id).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 将游标字符串解码为ID。
     */
    public static Long decode(String cursor) {
        if (cursor == null || cursor.isEmpty()) {
            return null;
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(cursor);
            return Long.parseLong(new String(decoded, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 构建游标分页结果。
     *
     * @param items     查询到的数据（需要多查询1条用于判断hasMore）
     * @param limit     请求的limit
     * @param idExtractor 从数据项中提取ID的函数
     * @param <T>       数据类型
     * @return 游标分页结果
     */
    public static <T> CursorPage<T> buildPage(List<T> items, int limit, Function<T, Long> idExtractor) {
        if (items == null || items.isEmpty()) {
            return CursorPage.empty();
        }

        boolean hasMore = items.size() > limit;
        List<T> pageItems = hasMore ? items.subList(0, limit) : items;

        String nextCursor = null;
        if (hasMore && !pageItems.isEmpty()) {
            T lastItem = pageItems.get(pageItems.size() - 1);
            nextCursor = encode(idExtractor.apply(lastItem));
        }

        return CursorPage.of(pageItems, nextCursor, hasMore);
    }

    /**
     * 构建带有时间戳的复合游标。
     * 格式: id:timestamp
     */
    public static String encodeComposite(Long id, Long timestamp) {
        if (id == null) {
            return null;
        }
        String value = id + ":" + (timestamp != null ? timestamp : 0);
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 解码复合游标。
     * @return [id, timestamp] 数组
     */
    public static long[] decodeComposite(String cursor) {
        if (cursor == null || cursor.isEmpty()) {
            return null;
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(cursor);
            String value = new String(decoded, StandardCharsets.UTF_8);
            String[] parts = value.split(":");
            if (parts.length >= 2) {
                return new long[]{Long.parseLong(parts[0]), Long.parseLong(parts[1])};
            }
            return new long[]{Long.parseLong(parts[0]), 0};
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 生成SQL WHERE条件（用于游标分页）。
     * 
     * @param cursorId  游标ID
     * @param descending 是否降序
     * @param idColumn   ID列名
     * @return SQL条件字符串
     */
    public static String buildCursorCondition(Long cursorId, boolean descending, String idColumn) {
        if (cursorId == null) {
            return "1=1";
        }
        String operator = descending ? "<" : ">";
        return idColumn + " " + operator + " " + cursorId;
    }
}
