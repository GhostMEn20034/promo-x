# The dev server, as yarn start runs it: the development build, with src/environments/environment.development.ts
FROM node:24-alpine
WORKDIR /app

# Don't ask about sharing usage data
ENV NG_CLI_ANALYTICS=false

# Cache the dependencies first
COPY package.json yarn.lock ./
RUN yarn install --frozen-lockfile

COPY . .

EXPOSE 4200

# 0.0.0.0, so the dev server is reachable from outside the container
CMD ["yarn", "start", "--host", "0.0.0.0"]
