package com.archipelago.pagination.example.domain;

/**
 * The shell-size class of a {@link SeaShell}. Stored in the database as the
 * enum name ({@code SMALL}, {@code MEDIUM}, {@code LARGE}) via
 * {@code @Enumerated(EnumType.STRING)}, and accompanied by a separate
 * {@code size_display_order SMALLINT} column populated from
 * {@link #displayOrder} for sort ordering.
 *
 * <p>Why a separate column rather than {@code EnumType.ORDINAL}? The
 * ordinal is fixed at compile time and reordering the enum changes the
 * persisted sort order silently. A dedicated column decouples storage
 * from declaration order, and the gap in {@code displayOrder} values
 * (10/20/30) leaves room to insert new sizes between existing ones
 * without renumbering.
 */
public enum Size {
    SMALL(10),
    MEDIUM(20),
    LARGE(30);

    private final int displayOrder;

    Size(int displayOrder) {
        this.displayOrder = displayOrder;
    }

    public int displayOrder() {
        return displayOrder;
    }
}
