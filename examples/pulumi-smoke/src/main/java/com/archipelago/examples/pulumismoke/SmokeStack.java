package com.archipelago.examples.pulumismoke;

import com.archipelago.core.pulumi.PulumiGradleBean;
import com.archipelago.core.pulumi.PulumiProject;
import com.pulumi.Context;
import com.pulumi.aws.s3.Bucket;
import com.pulumi.aws.s3.BucketArgs;
import com.pulumi.core.Output;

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

        String bucketName = "smoke-" + bean.stack() + "-" + bean.gitSha();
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
}
