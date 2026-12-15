package com.archipelago.core.pulumi.environment;

import com.archipelago.core.pulumi.PulumiGradleBean;

/**
 * ServiceLoader SPI (§4.10): the program resolves a factory whose {@link #id()}
 * matches {@code bean.cloud()}, so the program itself carries no cloud token and
 * a GCP/Azure implementation is one new module plus one {@code META-INF/services}
 * line.
 */
public interface EnvironmentFactory {

    /** The cloud this factory provisions, e.g. {@code "aws"} (matches {@code PulumiGradleBean.cloud()}). */
    String id();

    /** Build the provider {@link Environment} from the build facts the plugin injected. */
    Environment create(PulumiGradleBean bean);
}
