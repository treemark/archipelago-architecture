package com.archipelago.core.pulumi.environment;

/**
 * D50: stack names are free-form — a branch, an RC, an operator's name — so a
 * program-side sanitizer maps them to a deployable DNS label. The operator's
 * `-Pstack` value is never rewritten: {@link #sanitize(String)} is a
 * deterministic mapping, and a name with no DNS-safe form fails loudly in
 * `pulumiPreview` via {@link #requireValid(String)}.
 */
public final class DnsLabel {

    /** RFC 1035 single-label limit. */
    static final int MAX_LENGTH = 63;

    private DnsLabel() {
    }

    /**
     * Maps an arbitrary name to `[a-z0-9-]`: lowercased, every non-alphanumeric
     * run collapsed to a single `-`, leading/trailing `-` stripped. Does not
     * clamp the length — deployable labels use {@link #requireValid(String)}.
     */
    public static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        boolean pendingDash = false;
        for (int i = 0; i < value.length(); i++) {
            char c = Character.toLowerCase(value.charAt(i));
            boolean alphanumeric = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            if (alphanumeric) {
                if (pendingDash && out.length() > 0) {
                    out.append('-');
                }
                pendingDash = false;
                out.append(c);
            } else if (out.length() > 0) {
                pendingDash = true;
            }
        }
        return out.toString();
    }

    /**
     * The deployable form: {@link #sanitize(String)} plus the label bounds.
     * Throws when the name cannot be mapped to a label of 1..63 chars that
     * starts with an alphanumeric (it always does, after the leading-`-` strip).
     */
    public static String requireValid(String value) {
        String label = sanitize(value);
        if (label.isEmpty()) {
            throw new IllegalArgumentException("stack name '" + value + "' has no DNS-safe form");
        }
        if (label.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("stack name '" + value + "' sanitizes to " + label.length()
                    + " chars; DNS labels are at most " + MAX_LENGTH);
        }
        return label;
    }
}
