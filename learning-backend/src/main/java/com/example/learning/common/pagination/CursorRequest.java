package com.example.learning.common.pagination;


/**
 * 游标分页请求参数。
 */
public class CursorRequest {

    /** 游标值（首次请求为null） */
    private String cursor;

    /** 每页数量（默认20，最大100） */
    private Integer limit = 20;

    /** 排序方向：ASC 或 DESC */
    private String direction = "DESC";

    public int getLimit() {
        if (limit == null || limit <= 0) {
            return 20;
        }
        return Math.min(limit, 100);
    }

    public boolean isDescending() {
        return !"ASC".equalsIgnoreCase(direction);
    }
}
