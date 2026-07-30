package com.archipelago.plugins.island

import com.archipelago.plugins.publish.PublishUtils
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Plugin for island modules.
 * Defines an island as the aggregator for tier submodules.
 * Module names come from Gradle - no manual registration needed.
 *
 * Polyglot `assemble` contract: applying `archipelago.island` only pulls in
 * the `base` plugin, which provides an empty `assemble` task. The real
 * work happens in each tier submodule's `assemble` task (registered by
 * `archipelago.spring-service`, `archipelago.spring-lib`,
 * `archipelago.react-{lib,container}`, and `archipelago.pulumi`). When
 * `./gradlew assemble` is invoked from the repo root, Gradle walks the
 * `subprojects` graph and runs every project's `assemble`, producing a
 * uniform "build everything" experience regardless of language.
 */
class IslandPlugin implements Plugin<Project> {

    void apply(Project project) {
        project.plugins.apply('base')

        // Version from PublishUtils (gradle.properties for base version)
        project.version = PublishUtils.determineVersion(project)
    }
}
