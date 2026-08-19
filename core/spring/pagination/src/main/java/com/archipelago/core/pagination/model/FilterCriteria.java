package com.archipelago.core.pagination.model;


import lombok.Data;

@Data
public class FilterCriteria {
    String column;
    String value;
    Operator operator;
}
