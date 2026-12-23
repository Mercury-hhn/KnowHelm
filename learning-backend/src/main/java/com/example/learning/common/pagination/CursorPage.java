package com.example.learning.common.pagination;

import lombok.Data;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 游标分页响应封装。
 * 适用于大数据量列表的高性能分页。
 *
 * @param <T> 数据项类型
 */
@Data
@Accessors(chain = true)
public class CursorPage<T> {

    /** 当前页数据 */
    private List<T> items;

    /** 下一页游标（null表示没有更多数据） */
    private String nextCursor;

    /** 上一页游标（null表示是第一页） */
    private String prevCursor;

    /** 是否还有更多数据 */
    private boolean hasMore;

    /** 当前页大小 */
    private int size;

    /** 总数量（可选，某些场景可能不需要） */
    private Long total;

    public static <T> CursorPage<T> of(List<T> items, String nextCursor, boolean hasMore) {
        return new CursorPage<T>()
            .setItems(items)
            .setNextCursor(nextCursor)
            .setHasMore(hasMore)
            .setSize(items != null ? items.size() : 0);
    }

    public static <T> CursorPage<T> empty() {
        return new CursorPage<T>()
            .setItems(List.of())
            .setNextCursor(null)
            .setHasMore(false)
            .setSize(0);
    }
}
