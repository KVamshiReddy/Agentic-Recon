# The UI: static files served by nginx, which forwards API calls to the backend.
#   docker build -t recon-frontend ./frontend

# Stage 1: build the static files
FROM node:22-alpine AS build
WORKDIR /app
# The packages first: installed again only when the package files change.
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# vite.config.ts writes into the backend's target folder; here, use dist.
RUN npm run build -- --outDir dist

# Stage 2: serve them (this nginx image doesn't run as root)
FROM nginxinc/nginx-unprivileged:stable-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
