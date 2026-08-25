package com.archipelago.core.pagination.model;

public enum Operator {
    GREATER_THAN,
    LESS_THAN,
    EQUALS,
    CONTAINS,
    NOT_EQUALS,
    IS_NULL,
    IS_NOT_NULL,
    // Session B additions — the operator set the framework
    // accepts on the wire. Each member maps to an MUI
    // operator string in `core/react/pagination` and to a
    // JPA predicate in `core/spring/jpa`'s
    // `OperatorPredicates`. The enum is the single source
    // of truth; adding a member here is a framework-only
    // change (no consumer touches the resolver or the
    // adapter to pick it up).
    STARTS_WITH,
    ENDS_WITH,
    DOES_NOT_CONTAIN,
    IS_ANY_OF,
    GREATER_THAN_OR_EQUAL,
    LESS_THAN_OR_EQUAL,
}
