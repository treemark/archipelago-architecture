package com.archipelago.core.form.web;

/**
 * The set of validation "intents" the BFF's form endpoints
 * accept. The intent is communicated by the
 * {@link #HEADER} request header; the BFF's controller
 * dispatches to the matching validator group (or, in the
 * simplest implementation, sets a request attribute the
 * validator inspects).
 *
 * <p>Two intents:
 *
 * <ul>
 *   <li>{@link #SUBMIT_VALIDATE} (the default — sent by
 *       the 4 CRUD endpoints: create / read-for-edit /
 *       update / delete). Full validation: every Jakarta
 *       constraint fires, every domain rule fires. A
 *       missing required field is a 400.</li>
 *   <li>{@link #LIVE_VALIDATE} (sent by the 5th endpoint:
 *       {@code POST /api/<resource>/validate}). Partial
 *       validation: the BFF treats {@code null} fields as
 *       "not yet filled in" and skips the
 *       {@code @NotBlank} / {@code @NotNull} constraints
 *       on them. A field the user hasn't reached yet
 *       should not generate a wall of "this is required"
 *       errors. Domain rules still fire — those are
 *       independent of the form's completion state.</li>
 * </ul>
 *
 * <p>Wire format: the header value is the enum's JSON name
 * (lowercase) for human readability — the OpenAPI generator
 * emits the enum values verbatim. The header is
 * case-insensitive on the server side (Spring's
 * default header binding).
 */
public enum FormIntent {

    /**
     * Full validation. Sent by the 4 CRUD endpoints.
     * This is the default intent when the header is
     * absent (the header is {@code required = false} on
     * the controller method).
     */
    SUBMIT_VALIDATE,

    /**
     * Partial validation. Sent by the
     * {@code POST /api/<resource>/validate} endpoint.
     * The BFF skips the "required" constraints on
     * {@code null} fields but still runs every other
     * rule.
     */
    LIVE_VALIDATE;

    /**
     * The HTTP header name carrying the intent.
     * {@code X-Archipelago-Form-Intent}. Consumers
     * sending the header should set the value to the
     * enum's lowercase name (e.g.
     * {@code "live-validate"}).
     */
    public static final String HEADER = "X-Archipelago-Form-Intent";
}
