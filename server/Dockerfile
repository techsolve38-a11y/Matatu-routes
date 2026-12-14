FROM node:22-slim
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev
COPY tsconfig.json ./
COPY src ./src
ENV NODE_ENV=production
# Keep the SQLite database on a volume so it survives redeploys
ENV DB_PATH=/data/wakala.db
VOLUME /data
EXPOSE 8080
CMD ["npx", "tsx", "src/index.ts"]
