# Stage 1: Build frontend assets and bundle TypeScript server
FROM node:24-alpine AS builder
WORKDIR /app

COPY package.json .npmrc ./
RUN npm install --legacy-peer-deps --no-audit --no-fund

COPY . .
RUN npm run build && \
    npx esbuild server.ts --bundle --platform=node --format=esm --packages=external --outfile=server.mjs

# Stage 2: Minimal production runtime
FROM node:24-alpine AS runner
WORKDIR /app

ENV NODE_ENV=production \
    PORT=8000

COPY package.json .npmrc ./
RUN npm install --omit=dev --legacy-peer-deps --no-audit --no-fund && npm cache clean --force

COPY --from=builder /app/dist ./dist
COPY --from=builder /app/server.mjs ./server.mjs

RUN chown -R node:node /app
USER node

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
  CMD wget -qO- http://127.0.0.1:${PORT}/api/health >/dev/null 2>&1 || exit 1

STOPSIGNAL SIGTERM
CMD ["node", "server.mjs"]
