package com.archipelago.examples.pulumismoke;

import com.archipelago.core.pulumi.PulumiGradleBean;
import com.archipelago.core.pulumi.PulumiProject;
import com.pulumi.Context;
import com.pulumi.aws.s3.Bucket;
import com.pulumi.aws.s3.BucketArgs;
import com.pulumi.core.Output;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * M1 smoke stack: proves that the build facts arrive in-process (bean
 * injection), that the formatter renders the tree, and that the task graph wires
 * `classes` before the run. Deliberately throwaway — the real stacks arrive with
 * M3 (platform), M4 (atoll) and M5 (island).
 *
 * <p>Everything account-shaped comes from the bean
 * ({@code cloudConfig().get("accountId")}) — the program never reads
 * {@code System.getenv} and never contains a literal.
 */
public class SmokeStack implements PulumiProject {

    private PulumiGradleBean bean;

    @Override
    public void setBean(PulumiGradleBean bean) {
        this.bean = bean;
    }

    @Override
    public void accept(Context ctx) {
        if (bean == null) {
            throw new IllegalStateException(
                    "PulumiGradleBean was not injected — run this stack through "
                            + "`./gradlew :examples:pulumi-smoke:pulumiPreview` (or pulumiUp), not via the "
                            + "pulumi CLI directly.");
        }

        ctx.log().info("pulumi-smoke build facts:");
        ctx.log().info("  cloud:      " + bean.cloud());
        ctx.log().info("  stack:      " + bean.stack());
        ctx.log().info("  environment:" + (bean.environment() == null ? " (unset)" : " " + bean.environment()));
        ctx.log().info("  gitBranch:  " + bean.gitBranch());
        ctx.log().info("  gitSha:     " + bean.gitSha());
        ctx.log().info("  imageTag:   " + bean.imageTag());
        ctx.log().info("  accountId:  " + bean.cloudConfig("accountId", "(derived at run time)"));
        ctx.log().info("  region:     " + bean.cloudConfig("region", "(derived at run time)"));
        if (bean.containerImages().isEmpty()) {
            ctx.log().info("  images:     (none discovered)");
        } else {
            for (String path : bean.containerImages().keySet()) {
                ctx.log().info("  image " + path + " -> " + bean.image(path));
            }
        }

        // Stable across commits: account + stack pin the name, so a new sha
        // updates the bucket in place instead of replacing it (a reproducible
        // `no changes` on the second run). The sha still reaches the tags.
        String bucketName = "smoke-" + bean.stack() + "-" + bucketSuffix(bean);
        Bucket bucket = new Bucket("smoke-bucket", BucketArgs.builder()
                .bucket(bucketName)
                .tags(java.util.Map.of(
                        "archipelago:stack", bean.stack(),
                        "archipelago:git-sha", bean.gitSha()))
                .build());

        ctx.export("bucketName", bucket.bucket());
        ctx.export("stack", Output.of(bean.stack()));
        ctx.export("gitBranch", Output.of(bean.gitBranch()));
        ctx.export("imageTag", Output.of(bean.imageTag()));
    }

    /**
     * S3-safe, account-scoped suffix: the first 8 hex chars of
     * {@code sha256("<accountId>:<stack>")}. Deterministic (a rebuild in the same
     * account reuses the name) and unique enough that two accounts or two stacks
     * never collide in S3's global namespace.
     */
    private static String bucketSuffix(PulumiGradleBean bean) {
        String seed = bean.cloudConfig("accountId", "") + ":" + bean.stack();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(seed.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(8);
            for (int i = 0; i < 4; i++) {
                hex.append(String.format("%02x", hash[i] & 0xff));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required to derive the bucket name", e);
        }
    }
}
