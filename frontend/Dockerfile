# syntax=docker/dockerfile:1
#
# Builds the dashboard and serves it with Caddy, which is also the reverse proxy for the
# API. Browser and API share one origin, so no CORS is needed and the API port is never
# published.

FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# Empty base URL = same origin: the dashboard calls /api/... on the host that served it.
ENV VITE_API_BASE_URL=""
RUN npm run build

FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /app/dist /srv
