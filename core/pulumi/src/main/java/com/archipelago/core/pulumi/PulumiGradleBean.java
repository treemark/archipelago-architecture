package com.archipelago.core.pulumi;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Build facts handed from the Gradle build to the Pulumi program, by reference.
 *
 * <p>Fields (D13): {@code cloud}/{@code stack}/{@code environment} are the knobs
 * every program needs; {@code gitBranch}/{@code gitSha} let a program tag
 * resources to match the image tag; {@code containerImages} and
 * {@code artifactDirs} are keyed by <em>Gradle project path</em> (D8) so a
 * lookup is unambiguous; {@code params} is reserved (empty in v1) so a future
 * {@code requiredParams} feature stays additive; {@code cloudConfig} carries
 * provider addenda (account id, region, profile) that the program may forward
 * to a provider.
 *
 * <p>Constructed by the plugin through {@link #of} — the reflective bridge's
 * entry point. Keep that signature stable.
 */
public final class PulumiGradleBean {

    private final String cloud;
    private final String stack;
    private final String environment;
    private final String gitBranch;
    private final String gitSha;
    private final Map<String, String> containerImages;
    private final Map<String, String> artifactDirs;
    private final Map<String, String> params;
    private final Map<String, String> cloudConfig;

    private PulumiGradleBean(String cloud, String stack, String environment,
                             String gitBranch, String gitSha,
                             Map<String, String> containerImages,
                             Map<String, String> artifactDirs,
                             Map<String, String> params,
                             Map<String, String> cloudConfig) {
        this.cloud = cloud;
        this.stack = stack;
        this.environment = environment;
        this.gitBranch = gitBranch;
        this.gitSha = gitSha;
        this.containerImages = immutable(containerImages);
        this.artifactDirs = immutable(artifactDirs);
        this.params = immutable(params);
        this.cloudConfig = immutable(cloudConfig);
    }

    /**
     * Reflection-friendly factory used by {@code archipelago.pulumi-stack} (D31).
     * The plugin calls exactly this parameter list, so changing it is a breaking
     * change for the plugin.
     */
    public static PulumiGradleBean of(String cloud, String stack, String environment,
                                      String gitBranch, String gitSha,
                                      Map<String, String> containerImages,
                                      Map<String, String> artifactDirs,
                                      Map<String, String> params,
                                      Map<String, String> cloudConfig) {
        return new PulumiGradleBean(cloud, stack, environment, gitBranch, gitSha,
                containerImages, artifactDirs, params, cloudConfig);
    }

    public static Builder builder() {
        return new Builder();
    }

    public String cloud() {
        return cloud;
    }

    public String stack() {
        return stack;
    }

    public String environment() {
        return environment;
    }

    public String gitBranch() {
        return gitBranch;
    }

    public String gitSha() {
        return gitSha;
    }

    public Map<String, String> containerImages() {
        return containerImages;
    }

    public Map<String, String> artifactDirs() {
        return artifactDirs;
    }

    public Map<String, String> params() {
        return params;
    }

    public Map<String, String> cloudConfig() {
        return cloudConfig;
    }

    /** Tag shared by every image and resource built from this commit. */
    public String imageTag() {
        if (gitBranch == null || gitBranch.isEmpty()) {
            return gitSha == null ? "unknown" : gitSha;
        }
        return sanitizeTag(gitBranch) + "-" + (gitSha == null ? "unknown" : gitSha);
    }

    /** Full image reference for a Gradle path; throws with the key list when absent. */
    public String image(String gradlePath) {
        String ref = containerImages.get(gradlePath);
        if (ref == null) {
            throw new IllegalArgumentException(
                    "No container image for '" + gradlePath + "'. Known keys: " + containerImages.keySet()
                            + ". Add the module to `pulumi { images = [...] }`.");
        }
        return ref;
    }

    /** On-disk directory for a Gradle path; throws with the key list when absent. */
    public String artifactDir(String gradlePath) {
        String dir = artifactDirs.get(gradlePath);
        if (dir == null) {
            throw new IllegalArgumentException(
                    "No artifact directory for '" + gradlePath + "'. Known keys: " + artifactDirs.keySet());
        }
        return dir;
    }

    /** Provider addendum (account id / region / profile); {@code null} when absent. */
    public String cloudConfig(String key) {
        return cloudConfig.get(key);
    }

    public String cloudConfig(String key, String defaultValue) {
        return cloudConfig.getOrDefault(key, defaultValue);
    }

    @Override
    public String toString() {
        return "PulumiGradleBean{cloud=" + cloud + ", stack=" + stack
                + ", environment=" + environment + ", gitBranch=" + gitBranch
                + ", gitSha=" + gitSha + ", containerImages=" + containerImages
                + ", artifactDirs=" + artifactDirs.keySet()
                + ", cloudConfig=" + cloudConfig.keySet() + "}";
    }

    private static Map<String, String> immutable(Map<String, String> source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }

    /** Pulumi/ECR tags allow {@code [A-Za-z0-9_.-]}; branches often carry {@code /}. */
    static String sanitizeTag(String value) {
        return Objects.requireNonNull(value, "value").replace('/', '-').replace(' ', '-');
    }

    /** Mutable builder for hand-written beans and tests. */
    public static final class Builder {
        private String cloud;
        private String stack;
        private String environment;
        private String gitBranch;
        private String gitSha;
        private Map<String, String> containerImages = new LinkedHashMap<>();
        private Map<String, String> artifactDirs = new LinkedHashMap<>();
        private Map<String, String> params = new LinkedHashMap<>();
        private Map<String, String> cloudConfig = new LinkedHashMap<>();

        public Builder cloud(String value) {
            this.cloud = value;
            return this;
        }

        public Builder stack(String value) {
            this.stack = value;
            return this;
        }

        public Builder environment(String value) {
            this.environment = value;
            return this;
        }

        public Builder gitBranch(String value) {
            this.gitBranch = value;
            return this;
        }

        public Builder gitSha(String value) {
            this.gitSha = value;
            return this;
        }

        public Builder containerImages(Map<String, String> value) {
            this.containerImages = value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
            return this;
        }

        public Builder image(String gradlePath, String imageRef) {
            this.containerImages.put(gradlePath, imageRef);
            return this;
        }

        public Builder artifactDirs(Map<String, String> value) {
            this.artifactDirs = value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
            return this;
        }

        public Builder artifactDir(String gradlePath, String dir) {
            this.artifactDirs.put(gradlePath, dir);
            return this;
        }

        public Builder params(Map<String, String> value) {
            this.params = value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
            return this;
        }

        public Builder cloudConfig(Map<String, String> value) {
            this.cloudConfig = value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
            return this;
        }

        public PulumiGradleBean build() {
            return new PulumiGradleBean(cloud, stack, environment, gitBranch, gitSha,
                    containerImages, artifactDirs, params, cloudConfig);
        }
    }
}
