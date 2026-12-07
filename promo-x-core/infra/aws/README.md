# promo-x-core on AWS (ECS Fargate)

`ecs-fargate.yaml` creates the ECS cluster and service, the task definition, the security group, the log group and
the task execution role. The ECR repository already exists and isn't part of the stack: its name is the
`EcrRepositoryName` parameter. The deploy job in `.github/workflows/promo-x-core-ci.yml` runs on every
push to `master` that changes promo-x-core, once the tests pass:

1. builds the image and pushes it to ECR, tagged with the commit SHA;
2. registers a new revision of the task definition with that image;
3. runs it once as a migration task, with the `migrate` profile (`application-migrate.yaml`): it applies the Flyway
   migrations and exits, and a non-zero exit code stops the deploy;
4. points the service at the new revision and waits until it runs. A deployment whose tasks keep failing goes back to
   the previous revision (deployment circuit breaker), and the job fails.

The service has no load balancer: the task gets a public IP, which changes whenever a task is replaced (every
deploy). The address is in the ECS console: cluster → service → Tasks → task → Public IP; the API is on port 8000.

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

## Updating the stack later

The deploy job registers task definition revisions the stack doesn't know about. A stack update that changes the
task definition (an environment variable, CPU, memory) registers a new revision from the template and deploys it, so
give `ImageUri` the image that runs now, or the service goes back to an older one. The image is in the ECS console:
the service's task definition → container → Image.

## Logs

CloudWatch Logs, log group `/ecs/promox-core`, kept 7 days: the service's tasks and the migration tasks.
