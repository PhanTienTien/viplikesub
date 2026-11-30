# Build SPA.
FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# Phục vụ file tĩnh (Caddy chính ở trước sẽ proxy vào đây).
FROM caddy:2-alpine
COPY Caddyfile.static /etc/caddy/Caddyfile
COPY --from=build /src/dist /srv
EXPOSE 80
