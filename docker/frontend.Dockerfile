FROM node:26-alpine AS build
WORKDIR /app
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
COPY openapi/ /openapi/
RUN npm run build

FROM node:26-alpine
# Fixes that are newer than the base image. The server needs no npm, which brings vulnerable packages of its own.
RUN apk upgrade --no-cache \
    && rm -rf /usr/local/lib/node_modules /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack
WORKDIR /app
ENV NODE_ENV=production
ENV PORT=4200
COPY --from=build /app/dist/frontend /app/dist/frontend
EXPOSE 4200
CMD ["node", "dist/frontend/server/server.mjs"]
