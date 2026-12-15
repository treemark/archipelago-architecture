# core/pulumi/environment/aws

The AWS implementation of the environment contract: `AwsEnvironment`
(`ComponentResource` implementing `Environment`) and the `ServiceLoader`
`AwsEnvironmentFactory` (`id() = "aws"`).

**Level: environment (aws)**

## What it provisions (§5.7)

VPC (+ DNS), IGW + public route table, one reserved infra public subnet per AZ
(carved from the last `/24`), `natCount` NAT gateways, the ECS cluster
(`archipelago-<env>`), the two runtime KMS CMKs
(`alias/archipelago/<env>-config`, `-secrets`), the SSM root marker
(`/archipelago/<env>`), and one runtime task role `archipelago-<env>-task`
instantiated from the account template `archipelago-task-template` (D48). The
apex zone is looked up by name only — `hostedZone.create` is pinned `false`
(D38).

The environment is atoll-agnostic: nothing here is keyed by atoll, island or
stack. Atolls carve their own subnets inside the shared VPC and route to the
exported `natGatewayIds`; they own their own sub-zones, certificates and roles.

## Exports (§5.1.1)

`vpcId`, `vpcCidr`, `availabilityZones`, `publicRouteTableId`, `natGatewayIds`,
`reservedCidrs`, `taskRoleArn`, `clusterName`, `kmsConfigKeyArn`,
`kmsSecretsKeyArn`, `hostedZoneId`, `hostedZoneName`, `ssmRoot`.

## Dependency rules

- `com.pulumi:aws` is `implementation` (§4.10): atoll/island programs never
  compile against AWS types; they read the environment `StackReference`.
- Depends on `:core:pulumi:environment` only (`api`).
- No Gradle API, no committed identity (D30).
