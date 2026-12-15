package com.archipelago.core.pulumi.environment.aws;

import com.archipelago.core.pulumi.environment.Environment;
import com.archipelago.core.pulumi.environment.EnvironmentOutputs;
import com.archipelago.core.pulumi.environment.EnvironmentSpec;
import com.archipelago.core.pulumi.environment.InfraSubnets;
import com.archipelago.core.pulumi.environment.NetworkOutputs;
import com.pulumi.Context;
import com.pulumi.aws.ec2.*;
import com.pulumi.aws.ecs.*;
import com.pulumi.aws.iam.*;
import com.pulumi.aws.iam.inputs.*;
import com.pulumi.aws.kms.*;
import com.pulumi.aws.route53.Route53Functions;
import com.pulumi.aws.route53.inputs.GetZoneArgs;
import com.pulumi.aws.ssm.*;
import com.pulumi.aws.ssm.enums.*;
import com.pulumi.core.Either;
import com.pulumi.core.Output;
import com.pulumi.resources.ComponentResource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The AWS environment (D22/D46, §5.7): VPC + IGW + NAT, the ECS cluster, the
 * two runtime KMS CMKs, the apex zone lookup (D38) and one runtime task role
 * (D48). The environment is atoll-agnostic: it provisions nothing keyed by
 * atoll, island or stack. Per-atoll subnets, delegated sub-zones, certificates
 * and roles belong to the atoll stack, which reads the {@link EnvironmentOutputs}
 * this program exports.
 */
public class AwsEnvironment extends ComponentResource implements Environment {

    private static final String TYPE = "archipelago:environment:Environment";
    private static final String TASK_TEMPLATE = "archipelago-task-template";

    public AwsEnvironment(String name) {
        super(TYPE, name);
    }

    @Override
    public EnvironmentOutputs provision(Context ctx, EnvironmentSpec spec) {
        List<String> reservedCidrs = InfraSubnets.carve(spec.vpcCidr(), spec.azCount());

        // Apex zone, looked up by name (D38: hostedZone.create is pinned false).
        var apexZone = Route53Functions.getZone(GetZoneArgs.builder().name(spec.hostedZoneName()).build());
        Output<String> apexZoneId = apexZone.applyValue(z -> z.zoneId());

        // --- VPC + IGW + public route table ---------------------------------
        var vpc = new Vpc("vpc", VpcArgs.builder()
                .cidrBlock(spec.vpcCidr())
                .enableDnsSupport(true)
                .enableDnsHostnames(true)
                .tags(tags(spec))
                .build());
        var igw = new InternetGateway("igw", InternetGatewayArgs.builder()
                .vpcId(vpc.id()).tags(tags(spec)).build());
        var publicRt = new RouteTable("public-rt", RouteTableArgs.builder()
                .vpcId(vpc.id()).tags(tags(spec)).build());
        new Route("public-route", RouteArgs.builder()
                .routeTableId(publicRt.id()).destinationCidrBlock("0.0.0.0/0").gatewayId(igw.id()).build());

        // --- infra public subnets (one per AZ) hosting the NAT gateways -------
        List<String> azs = azs(spec);
        List<Subnet> infraSubnets = new ArrayList<>();
        for (int j = 0; j < spec.azCount(); j++) {
            var subnet = new Subnet("infra-public-" + j, SubnetArgs.builder()
                    .vpcId(vpc.id())
                    .cidrBlock(reservedCidrs.get(j))
                    .availabilityZone(azs.get(j))
                    .mapPublicIpOnLaunch(true)
                    .tags(tags(spec))
                    .build());
            new RouteTableAssociation("rta-infra-public-" + j, RouteTableAssociationArgs.builder()
                    .subnetId(subnet.id()).routeTableId(publicRt.id()).build());
            infraSubnets.add(subnet);
        }

        // --- NAT gateways ------------------------------------------------------
        List<Output<String>> natIds = new ArrayList<>();
        for (int i = 0; i < spec.natCount(); i++) {
            var eip = new Eip("nat-eip-" + i, EipArgs.builder().domain("vpc").tags(tags(spec)).build());
            var nat = new NatGateway("nat-" + i, NatGatewayArgs.builder()
                    .allocationId(eip.allocationId())
                    .subnetId(infraSubnets.get(i % infraSubnets.size()).id())
                    .tags(tags(spec))
                    .build());
            natIds.add(nat.id());
        }
        Output<List<String>> natGatewayIds = Output.all(natIds);

        // --- ECS cluster ------------------------------------------------------
        var cluster = new Cluster("cluster", ClusterArgs.builder()
                .name("archipelago-" + spec.env())
                .tags(tags(spec))
                .build());

        // --- runtime KMS pair (config + secrets) ------------------------------
        var configKey = new Key("config-key", KeyArgs.builder()
                .description("archipelago " + spec.env() + " config CMK (SSM SecureString)")
                .enableKeyRotation(true)
                .tags(tags(spec))
                .build());
        var secretsKey = new Key("secrets-key", KeyArgs.builder()
                .description("archipelago " + spec.env() + " secrets CMK (Secrets Manager)")
                .enableKeyRotation(true)
                .tags(tags(spec))
                .build());
        new Alias("config-key-alias", AliasArgs.builder()
                .name("alias/archipelago/" + spec.env() + "-config")
                .targetKeyId(configKey.id())
                .build());
        new Alias("secrets-key-alias", AliasArgs.builder()
                .name("alias/archipelago/" + spec.env() + "-secrets")
                .targetKeyId(secretsKey.id())
                .build());

        // --- SSM root marker ---------------------------------------------------
        new Parameter("ssm-root", ParameterArgs.builder()
                .name(spec.ssmRoot())
                .type(ParameterType.String)
                .value(spec.env())
                .tags(tags(spec))
                .build());

        // --- one runtime task role from the account template (D48) -------------
        var template = IamFunctions.getRole(GetRoleArgs.builder().name(TASK_TEMPLATE).build());
        Output<Either<String, PolicyDocumentArgs>> trust =
                template.applyValue(r -> Either.<String, PolicyDocumentArgs>ofLeft(r.assumeRolePolicy()));
        var taskRole = new Role("task-role", RoleArgs.builder()
                .name(taskRoleName(spec))
                .assumeRolePolicy(trust)
                .tags(tags(spec))
                .build());

        NetworkOutputs network = new NetworkOutputs(
                vpc.id(), spec.vpcCidr(), azs, publicRt.id(), natGatewayIds, reservedCidrs);

        return new EnvironmentOutputs(
                network, taskRole.arn(), cluster.name(), configKey.arn(), secretsKey.arn(),
                apexZoneId, spec.hostedZoneName(), spec.ssmRoot());
    }

    private static List<String> azs(EnvironmentSpec spec) {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < spec.azCount(); i++) {
            list.add(spec.region() + (char) ('a' + i));
        }
        return list;
    }

    private static String taskRoleName(EnvironmentSpec spec) {
        return ("archipelago-" + spec.env() + "-task").toLowerCase();
    }

    private static Map<String, String> tags(EnvironmentSpec spec) {
        Map<String, String> t = new LinkedHashMap<>();
        t.put("archipelago:env", spec.env());
        t.put("archipelago:managed-by", "archipelago.pulumi-stack");
        return t;
    }
}