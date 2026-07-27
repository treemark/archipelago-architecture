package com.archipelago.atoll.service.permissions;

import com.archipelago.atoll.spring.auth.Permission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Returns the permissions granted to the current user.
 * Source of truth is TBD — likely a future auth island.
 */
@RestController
@RequestMapping("/api/shell/permissions")
public class PermissionsController {

    @GetMapping("/me")
    public List<Permission> myPermissions() {
        return List.of();
    }
}
