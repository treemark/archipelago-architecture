package com.archipelago.atoll.service.user;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Returns the currently authenticated user. Auth source is TBD — likely a
 * future auth island. For now this returns a placeholder so the shell can
 * render its frame chrome.
 */
@RestController
@RequestMapping("/api/shell/user")
public class CurrentUserController {

    @GetMapping("/me")
    public CurrentUserDto me() {
        return new CurrentUserDto("placeholder", "Placeholder User", null);
    }
}
