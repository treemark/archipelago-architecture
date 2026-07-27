// atoll-pulumi Stack entry. Concrete AWS resources (VPC, ECS, CloudFront, ALB,
// Route53, ACM) belong in this package. Each island's remoteEntry.js URL is
// published to SSM Parameter Store under
// /archipelago/${environment}/islands/${islandName}/remoteEntryUrl so the shell
// can resolve remotes without static configuration.
public final class Stack {
    private Stack() {
    }
}
