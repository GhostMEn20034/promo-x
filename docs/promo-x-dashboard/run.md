# Running promo-x-dashboard

promo-x-dashboard is the staff web app for promo-x-core, written in Angular. It needs Keycloak and promo-x-core
running, as described in [Running promo-x](../run.md).

## Prerequisites

- Node.js and Yarn 1 (the project pins `yarn@1.22.22` in `package.json`), or Docker, to run it
  [in Docker](#in-docker).
- Keycloak with the dashboard's client, below.
- promo-x-core on http://localhost:8000 with the `dev` profile, which allows the dashboard's origin
  (http://localhost:4200) through CORS. See [Running promo-x-core](../promo-x-core/run.md).

## Keycloak client

The dashboard logs in with the authorization code flow and PKCE, so the user signs in on Keycloak's page before the
app opens. The [example realm](../run.md#importing-the-example-realm) already has its client; with your own realm,
create it in the realm promo-x-core trusts (`promo-x-dev` by default):

| Setting | Value |
|---|---|
| Client ID | `promo-x-web` |
| Client authentication | Off (a public client) |
| Authentication flow | Standard flow |
| Valid redirect URIs | `http://localhost:4200/*` |
| Valid post logout redirect URIs | `http://localhost:4200/*` |
| Web origins | `http://localhost:4200` |
| PKCE method (Advanced) | `S256` |

The access token needs the user's realm roles in a top-level `roles` claim, the same mapper promo-x-core needs.
Give each user the roles of what they work on: `promotion-manager`, `employee`, `auditor` or `admin`. The dashboard
hides what a user's roles don't allow, and promo-x-core enforces them.

## Run

```bash
cd promo-x-dashboard
yarn install
yarn start
```

The dashboard runs on http://localhost:4200 and reloads when a source file changes. It redirects to Keycloak to log
in first.

### In Docker

The same dev server also runs in a container, without Node.js or Yarn on your machine:

```bash
cd promo-x-dashboard
docker compose -f docker-compose-dev.yaml up -d --build
```

It is `yarn start` inside the container, with the same development build, on the same http://localhost:4200. The
compose file mounts `src/` and `public/` from your machine, so the page still reloads when a file changes. The
container needs no network to Keycloak or promo-x-core: the browser calls them itself, on `localhost`.

- Stop a `yarn start` that's running first: both use port 4200, the origin Keycloak and promo-x-core's CORS allow.
- Run `up -d --build` again after changing `package.json`, `yarn.lock` or `angular.json`: they're part of the image,
  not mounted.

```bash
docker compose -f docker-compose-dev.yaml logs -f promo_x_dashboard   # the dev server's output and build errors
docker compose -f docker-compose-dev.yaml down
```

## Configuration

The URLs are compiled into the app, from the environment files in `src/environments/`:

| File | Used by |
|---|---|
| `environment.development.ts` | `yarn start` |
| `environment.ts` | `yarn build`, the production build |

| Setting | Default | Meaning |
|---|---|---|
| `apiUrl` | `http://localhost:8000` | promo-x-core's base URL. Only requests to it get the user's token |
| `auth.url` | `http://localhost:8080` | Keycloak's base URL |
| `auth.realm` | `promo-x-dev` | The realm |
| `auth.clientId` | `promo-x-web` | The client above |

## Build

```bash
yarn build
```

The production build goes to `dist/promo-x-dashboard/browser/`: static files any web server can serve. Edit
`environment.ts` for the target environment before building, since the URLs are part of the build. The server must
answer every path the app doesn't have as a file with `index.html`, so a page opened by its URL, such as a
storefront's, loads the app. Add the dashboard's URL to the client's redirect URIs and web origins in Keycloak, and
to promo-x-core's CORS origins (`app.cors.allowed-origins`).
