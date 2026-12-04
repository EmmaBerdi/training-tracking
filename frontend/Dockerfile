FROM node:22.23.5-alpine@sha256:1314fb30ec37592d5845e5a160d522c0e680972aa534549940b8d73bde88481a AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .

# Same-origin deploys (nginx proxying /api to the backend, see deploy/nginx.pi.conf) build with
# "/api". Left unset the bundle falls back to window.API_BASE, as the GitHub Pages build does.
ARG VITE_API_BASE
ENV VITE_API_BASE=$VITE_API_BASE
# The release being built, passed in because the build context has no .git to read it from.
ARG VITE_APP_VERSION
ENV VITE_APP_VERSION=$VITE_APP_VERSION
RUN npm run build

FROM nginx:1.31.2-alpine@sha256:54f2a904c251d5a34adf545a72d32515a15e08418dae0266e23be2e18c66fefa
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
