package com.archipelago.atoll.spring.auth;

/**
 * Shell-level permission identifier. Concrete catalog of permissions lives in
 * consumer repos; this enum is the shell's framing taxonomy only.
 */
public enum Permission {
    SHELL_VIEW,
    SHELL_ADMIN,
    ALERTS_DISMISS,
    NAV_CUSTOMIZE
}
