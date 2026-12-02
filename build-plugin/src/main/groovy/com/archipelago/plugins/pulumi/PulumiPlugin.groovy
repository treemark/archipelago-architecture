package com.archipelago.plugins.pulumi

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Deprecated alias for {@link PulumiLibPlugin} (D29).
 *
 * <p>Kept so existing consumer build files keep working; delete at M10 once
 * `documentation/architecture/patterns.md` has been updated. New code applies
 * {@code archipelago.pulumi-lib} (libraries) or {@code archipelago.pulumi-stack}
 * (stack lifecycle).
 *
 * @deprecated use {@code archipelago.pulumi-lib}
 */
@Deprecated
class PulumiPlugin implements Plugin<Project> {

    static final String PLUGIN_ID = 'archipelago.pulumi'

    @Override
    void apply(Project project) {
        project.logger.warn(
                "[archipelago.pulumi] is deprecated; apply '${PulumiLibPlugin.PLUGIN_ID}' " +
                        "(libraries) or '${PulumiStackPlugin.PLUGIN_ID}' (stacks) instead — see D29.")
        project.plugins.apply(PulumiLibPlugin.PLUGIN_ID)
    }
}

