package com.archipelago.pagination.example.form;

import com.archipelago.pagination.example.domain.Size;

import java.util.UUID;

/**
 * The type-ahead projection of a {@link com.archipelago.pagination.example.domain.Beach}
 * — the small {@code {id, name}} shape the form DTO carries
 * and the type-ahead endpoint returns. Matches the
 * {@code typeAhead.valueField = "id"} and
 * {@code typeAhead.labelField = "name"} declarations in
 * {@link ShellFormMetadata#definition()}.
 *
 * <p>The shape is intentionally narrow: a form DTO that
 * carries the full {@code Beach} entity (with its
 * {@code region} field, its UUIDv7 version, its
 * {@code createdAt} / {@code updatedAt} timestamps) would
 * be a wire-shape leak. The form DTO only knows what the
 * user can pick or see; the type-ahead is the only place
 * {@code Beach} crosses the BFF boundary in a form context.
 */
public record BeachOption(UUID id, String name) {
}