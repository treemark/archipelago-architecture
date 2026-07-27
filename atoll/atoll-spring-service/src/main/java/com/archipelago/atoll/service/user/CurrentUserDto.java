package com.archipelago.atoll.service.user;

public record CurrentUserDto(
        String id,
        String displayName,
        String tenantId
) {
}
