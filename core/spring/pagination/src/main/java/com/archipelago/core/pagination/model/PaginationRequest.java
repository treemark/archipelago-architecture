package com.archipelago.core.pagination.model;

import lombok.Data;

import java.util.List;

@Data
public class PaginationRequest {
    List<SortBy> sortBy;
    long start;
    int pageSize;
}
