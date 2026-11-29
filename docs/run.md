# Running promo-x

How to run promo-x on your machine. The shared infrastructure, Keycloak, comes first; each service then has its
own guide.

Prerequisites: JDK 25 and Docker.

## 1. Start Keycloak

Keycloak issues the JWTs that promo-x checks. It runs on http://localhost:8080 (admin / admin), and its compose
file uses an external network:

```bash
docker network create promo-x-network
docker compose -f common-infra/dev/docker-compose.dev.yaml up -d
```

Then create the realm. Import the example below, or create a realm with your clients and roles, and a mapper that
puts the roles in a top-level `roles` claim.

### Importing the example realm

[`common-infra/dev/keycloak/promo-x-dev-realm-example.json`](../common-infra/dev/keycloak/promo-x-dev-realm-example.json)
is a complete dev realm, `promo-x-dev`, the one promo-x-core and the dashboard expect by default. To import it, open
http://localhost:8080, log in as admin, then Manage realms → Create realm → Resource file: choose the file, then
Create.

It has:

| | |
|---|---|
| `promo-x-web` | The dashboard's client: public, standard flow with PKCE, for http://localhost:4200 |
| `promo-x-integration-client` | A confidential client with a service account that has `integration-client`, for services calling the API |
| `promo-x-api-postman-integration` | A public client for Postman, with PKCE and Postman's callback URL |
| `promo-x-api` | Holds the API's client roles: `promotion-manager`, `auditor` and `integration-client` |
| Realm roles | `employee`, and `admin`, which includes `employee`, `promotion-manager` and `auditor` |
| `promo-x-base` client scope | Puts the realm and `promo-x-api` roles in the top-level `roles` claim |

After the import:

1. **Regenerate the integration client's secret.** The export doesn't contain it: the client is imported with the
   literal secret `**********`. In Clients → `promo-x-integration-client` → Credentials, Regenerate, and use the new
   secret.
2. **Create the users.** The export has none, other than the service account. In Users, create one, set its password
   (Credentials), and assign its roles (Role mapping): `employee` or `admin` from the realm, or `promotion-manager`
   or `auditor`, filtered by clients, from `promo-x-api`.

The same file can be the base of a stage realm: change the `realm` name, and the redirect URIs and web origins of
`promo-x-web` to the dashboard's URL, before importing. Then regenerate the secret and create the users as above.
`IDP_ISSUER_URL` names the realm, so it changes too.

## 2. Run the services

- [promo-x-core](promo-x-core/run.md): its database and Redis, migrations, environment variables and profiles,
  and its logs, including how to read them in Docker, Elastic Beanstalk and Kubernetes. It runs on your machine or
  in a container, with Docker Compose; in a container, it also needs `IDP_JWK_SET_URI`, with `IDP_ISSUER_URL`
  still on `localhost`.
- [promo-x-dashboard](promo-x-dashboard/run.md): the staff web app. Its Keycloak client, configuration and build.
  Its dev server runs with `yarn start` or in a container, with Docker Compose. Start promo-x-core first.
