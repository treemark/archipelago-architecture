package com.archipelago.core.pulumi.environment.aws;

import com.archipelago.core.pulumi.PulumiGradleBean;
import com.archipelago.core.pulumi.environment.Environment;
import com.archipelago.core.pulumi.environment.EnvironmentFactory;

/**
 * {@code id() = "aws"} (§4.10): the ServiceLoader entry that maps
 * {@code bean.cloud() == "aws"} to the AWS environment implementation. The bean
 * is accepted but unused here — the spec is read by the program and handed to
 * {@link AwsEnvironment#provision}.
 */
public final class AwsEnvironmentFactory implements EnvironmentFactory {

    @Override
    public String id() {
        return "aws";
    }

    @Override
    public Environment create(PulumiGradleBean bean) {
        return new AwsEnvironment("environment");
    }
}
