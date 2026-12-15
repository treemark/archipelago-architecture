package com.archipelago.examples.environment;

import com.archipelago.core.pulumi.PulumiGradleBean;
import com.archipelago.core.pulumi.PulumiProject;
import com.archipelago.core.pulumi.environment.Environment;
import com.archipelago.core.pulumi.environment.EnvironmentFactory;
import com.archipelago.core.pulumi.environment.EnvironmentOutputs;
import com.archipelago.core.pulumi.environment.EnvironmentSpec;
import com.pulumi.Context;

import java.util.ServiceLoader;

/**
 * The environment stack program (§4.10): read the spec, resolve the factory by
 * {@code bean.cloud()}, provision, export. No AWS type and no account id appears
 * here — the factory is the only cloud token.
 */
public class EnvironmentStack implements PulumiProject {

    private PulumiGradleBean bean;

    @Override
    public void setBean(PulumiGradleBean bean) {
        this.bean = bean;
    }

    @Override
    public void accept(Context ctx) {
        EnvironmentSpec spec = EnvironmentSpec.fromConfig(
                ctx.config(), bean.environment(), bean.cloudConfig("region", ""));
        Environment environment = resolveFactory(bean.cloud()).create(bean);
        EnvironmentOutputs out = environment.provision(ctx, spec);

        ctx.export("vpcId", out.network().vpcId());
        ctx.export("vpcCidr", out.network().vpcCidr());
        ctx.export("availabilityZones", out.network().availabilityZones());
        ctx.export("publicRouteTableId", out.network().publicRouteTableId());
        ctx.export("natGatewayIds", out.network().natGatewayIds());
        ctx.export("reservedCidrs", out.network().reservedCidrs());
        ctx.export("taskRoleArn", out.taskRoleArn());
        ctx.export("clusterName", out.clusterName());
        ctx.export("kmsConfigKeyArn", out.kmsConfigKeyArn());
        ctx.export("kmsSecretsKeyArn", out.kmsSecretsKeyArn());
        ctx.export("hostedZoneId", out.hostedZoneId());
        ctx.export("hostedZoneName", out.hostedZoneName());
        ctx.export("ssmRoot", out.ssmRoot());
    }

    private static EnvironmentFactory resolveFactory(String cloud) {
        for (EnvironmentFactory factory : ServiceLoader.load(EnvironmentFactory.class)) {
            if (factory.id().equals(cloud)) {
                return factory;
            }
        }
        throw new IllegalStateException(
                "no EnvironmentFactory for cloud '" + cloud + "' on the classpath");
    }
}
