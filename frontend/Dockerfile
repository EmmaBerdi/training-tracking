FROM node:22.23.5-alpine@sha256:4e5e4d771c83a7427bf92fa7706b43a3bb0e0374ff2583319a4af2e46e05e694 AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .

# Same-origin deploys (nginx proxying /api to the backend, see deploy/nginx.pi.conf) build with
# "/api". Left unset, the bundle uses window.API_BASE or else http://localhost:8080/api.
ARG VITE_API_BASE
ENV VITE_API_BASE=$VITE_API_BASE
# The release being built, passed in because the build context has no .git to read it from.
ARG VITE_APP_VERSION
ENV VITE_APP_VERSION=$VITE_APP_VERSION
# Browser telemetry's OTLP/HTTP endpoint ("/otlp" behind deploy/nginx.pi.conf). Unset, the build
# has no telemetry at all.
ARG VITE_OTLP_ENDPOINT
ENV VITE_OTLP_ENDPOINT=$VITE_OTLP_ENDPOINT
RUN npm run build

FROM nginx:1.31.10-alpine@sha256:7fc0fb4af7bf006aeb31aea88069976060f8f0a0a86b667126742cc17f4e31ae
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
