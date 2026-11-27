# XianFires Accounting: Node.js app image. MySQL runs in its own container (see docker-compose.yml).
FROM node:22-bookworm-slim

# mysqldump / mysql for the Backup page.
RUN apt-get update \
  && apt-get install -y --no-install-recommends default-mysql-client \
  && rm -rf /var/lib/apt/lists/*

ENV NODE_ENV=production
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --omit=dev && npm cache clean --force

COPY . .
# storage/ holds backups, receipts and logs; it is a volume in docker-compose.yml.
RUN mkdir -p storage && chown -R node:node storage
USER node

EXPOSE 3000
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:' + (process.env.PORT || 3000) + '/api/v1/health').then((r) => process.exit(r.ok ? 0 : 1)).catch(() => process.exit(1))"

# migrate.js is safe to re-run: it creates missing tables and runs each data step once.
CMD ["sh", "-c", "node migrate.js --yes && exec node index.js"]
