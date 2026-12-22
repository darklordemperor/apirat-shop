FROM node:24-alpine AS build
WORKDIR /app
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM node:24-alpine
WORKDIR /app
ENV NODE_ENV=production
ENV PORT=4200
COPY --from=build /app/dist/frontend /app/dist/frontend
EXPOSE 4200
CMD ["node", "dist/frontend/server/server.mjs"]
