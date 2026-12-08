# promo-x-core on AWS (ECS Fargate)

`ecs-fargate.yaml` creates the ECS cluster and service, the task definition, the security groups, the log group, the
task execution role and the HTTPS endpoint. After its first creation, the workflow's infra job applies changes to it
(see "Updating the stack later"). The ECR repository already exists and isn't part of the stack: its name is the
`EcrRepositoryName` parameter. The deploy job in `.github/workflows/promo-x-core-ci.yml` runs on every
push to `master` that changes promo-x-core, once the tests pass:

1. builds the image and pushes it to ECR, tagged with the commit SHA;
2. registers a new revision of the task definition with that image;
3. runs it once as a migration task, with the `migrate` profile (`application-migrate.yaml`): it applies the Flyway
   migrations and exits, and a non-zero exit code stops the deploy;
4. points the service at the new revision and waits until it runs. A deployment whose tasks keep failing goes back to
   the previous revision (deployment circuit breaker), and the job fails.

The API is served over HTTPS by API Gateway, at the stack's `ApiUrl` output
(`https://<api id>.execute-api.<region>.amazonaws.com`, AWS's certificate, no domain needed). There's no load balancer:
API Gateway reaches the task through a VPC link, at the address ECS registers in Cloud Map for each running task, so
the URL stays the same across deploys. The task accepts traffic from the VPC link only; its public IP is for outbound
traffic (ECR, Secrets Manager, the database). API Gateway gives up on a request after 30 seconds.

The dashboard's `PROMOX_API_URL` (GitHub variable of promo-x-dashboard's deploy) is the `ApiUrl` output.

The service scales between 1 and 3 tasks (the scalable target's `MinCapacity` and `MaxCapacity`), adding one when
their average CPU stays above 70% and removing one, more slowly, when it stays well below. `DesiredCount` is only the
starting number; `0` stops the service and removes its auto scaling. Each task holds up to 10 database connections
(`SQL_POOL_MAX_SIZE`), so the database must accept 10 × `MaxCapacity`, plus the migration task's. A new task takes a
minute or two to start, so scaling absorbs sustained load, not sudden spikes.

## Configuration

| Where                                             | What                                                          |
|---------------------------------------------------|---------------------------------------------------------------|
| Secrets Manager secret → task environment         | `SQL_HOST`, `SQL_DATABASE`, `SQL_USER`, `SQL_PASSWORD`, `REDIS_HOST`, `REDIS_PASSWORD` |
| GitHub, environment `production`, secrets         | `AWS_ROLE_ARN`: the role the deploy job assumes; `AWS_PROMO_X_CORE_SECRET_ARN`: the secret's full ARN |
| GitHub, environment `production`, variables       | `AWS_REGION`: the stack's region, e.g. `eu-central-1`; `ECR_REPOSITORY`; `IDP_ISSUER_URL`; `PROMO_X_DASHBOARD_URL`: becomes `CORS_ALLOWED_ORIGINS` |

On every deploy, the job sets `IDP_ISSUER_URL`, `CORS_ALLOWED_ORIGINS` and the secret's six keys in the task definition
from the GitHub values above, so those win over the stack parameters `IdpIssuerUrl`, `CorsAllowedOrigins` and
`AppSecretArn`. Give the stack the same values anyway: they're what runs until the first deploy, and what a stack
update brings back until the next one. `AWS_PROMO_X_CORE_SECRET_ARN` must equal `AppSecretArn`, because the execution
role may read only that secret.

The deploy job expects the stack's default `AppName`, `promox-core`: it uses the names `promox-core` (container),
`promox-core-cluster`, `promox-core-service` and `promox-core-task`. It pushes to the repository named by its
`ECR_REPOSITORY`, which must equal the stack's `EcrRepositoryName`.

## First deployment

1. **Secret.** In Secrets Manager, create a secret (Other type of secret) with the keys `SQL_HOST` (host and port,
   e.g. `mydb.abc123.eu-central-1.rds.amazonaws.com:5432`), `SQL_DATABASE`, `SQL_USER`, `SQL_PASSWORD`, `REDIS_HOST`
   (host and port, e.g. `redis.example.com:6379`) and `REDIS_PASSWORD`. Copy its full ARN, which ends in a random
   6-character suffix (`...:secret:promox-core-AbC123`).

2. **Stack, without running tasks.** Create the stack with `DesiredCount` `0`: the database has no schema until the
   deploy job's migration task runs (step 4). `ImageUri` is still required, but nothing pulls it while no task runs;
   any value works.

   ```bash
   aws cloudformation deploy \
     --stack-name promox-core \
     --template-file promo-x-core/infra/aws/ecs-fargate.yaml \
     --capabilities CAPABILITY_NAMED_IAM \
     --parameter-overrides \
       EcrRepositoryName=<existing repository name> \
       VpcId=vpc-... \
       SubnetIds=subnet-...,subnet-... \
       DesiredCount=0 \
       ImageUri=placeholder \
       IdpIssuerUrl=<vars.IDP_ISSUER_URL> \
       CorsAllowedOrigins=<vars.PROMO_X_DASHBOARD_URL> \
       AppSecretArn=arn:aws:secretsmanager:<region>:<account>:secret:<name>-AbC123
   ```

3. **GitHub.** Set the secrets and variables from the table above in the `production` environment. The job assumes the role through
   GitHub's OIDC provider, as a job of that environment, so the role's trust policy must allow this subject:

   ```json
   "Condition": {
     "StringEquals": {
       "token.actions.githubusercontent.com:aud": "sts.amazonaws.com",
       "token.actions.githubusercontent.com:sub": "repo:<owner>/promo-x:environment:production"
     }
   }
   ```

4. **First image.** Push to `master` (or re-run the last workflow run on `master`). The job pushes the image, runs
   the migrations and deploys; with `DesiredCount` `0`, no task starts yet.

5. **Start the service.** Update the stack with `DesiredCount=1` and `ImageUri` set to the image the job pushed, the
   stack's `RepositoryUri` output followed by `:<commit SHA>`.

6. **Stack updates from the workflow.** Create the stack of `cfn-deploy-role.yaml` once, by hand, with an
   administrator's credentials (it creates IAM resources). It creates `promox-core-cfn-role`, the role CloudFormation
   updates the app stack with, and attaches the policy `promox-core-github-stack-update` to the GitHub deploy role:

   ```bash
   aws cloudformation deploy \
     --stack-name promox-core-cfn-deploy-role \
     --template-file promo-x-core/infra/aws/cfn-deploy-role.yaml \
     --capabilities CAPABILITY_NAMED_IAM
   ```

   Its parameters default to the names used here (`AppName` and `AppStackName` `promox-core`, `GitHubDeployRoleName`
   `github-actions-promox-deploy`). Create it, and the app stack, before merging a change to `ecs-fargate.yaml`: the
   infra job fails while either is missing.

## Updating the stack later

**From the workflow (the usual way).** Change `ecs-fargate.yaml` and merge it to `master`. The workflow's infra job
updates the stack before the deploy job runs, with:

- `ImageUri`: the image the service runs now, read from the service, so the update never rolls it back;
- `AppSecretArn`, `IdpIssuerUrl`, `CorsAllowedOrigins`: from GitHub, the same values the deploy job uses;
- every other parameter: the stack's current value.

CloudFormation acts with `promox-core-cfn-role`, which can manage only this template's resource types; the GitHub role
may only start the update. If the update fails, the job prints the stack's failed events, and CloudFormation rolls the
stack back. `cfn-deploy-role.yaml` is never deployed by the workflow: it grants the workflow its permissions, so a
change to it is applied by hand, as in step 6.

Sizes and scaling (task CPU and memory, the port, `MinCapacity`, `MaxCapacity`, the CPU target) are plain values in
the template, so a change to them goes through the workflow like any other.

**Parameters** (`DesiredCount`, `VpcId`, `SubnetIds`, `EcrRepositoryName`) keep their value when the workflow updates
the stack, even when their default in the template changes. Change one by hand: in the console, stack → Update → Use
existing template, with `ImageUri` set to the image that runs now (ECS console: the service's task definition →
container → Image). A stack update that changes the task definition registers a new revision from the template and
deploys it, so an older `ImageUri` puts the service back on an older image.

## Logs

CloudWatch Logs, log group `/ecs/promox-core`, kept 7 days: the service's tasks and the migration tasks.
