package com.yviang.gobeyond.dto;

import lombok.Data;

import java.util.List;

/**
 * 通用分页响应
 */
@Data
public class PageResult<T> {
    private List<T> list;
    private long total;
    private int page;
    private int size;
    private int totalPages;

    public static <T> PageResult<T> of(List<T> list, long total, int page, int size) {
        PageResult<T> result = new PageResult<>();
        result.setList(list);
        result.setTotal(total);
        result.setPage(page);
        result.setSize(size);
        result.setTotalPages(size > 0 ? (int) ((total + size - 1) / size) : 0);
        return result;
    }
}
