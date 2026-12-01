FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production
COPY --chown=node:node server.mjs update-manifest.mjs signaling.mjs broker.mjs room-storage.mjs ./
RUN mkdir -p /app/state && chown node:node /app/state && chmod 700 /app/state
COPY --chown=node:node watch/ ./watch/
USER node
VOLUME ["/app/state"]
EXPOSE 3000
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 CMD ["node","-e","fetch('http://127.0.0.1:'+(process.env.PORT||3000)+'/health').then(r=>{if(!r.ok)process.exit(1)}).catch(()=>process.exit(1))"]
CMD ["node","server.mjs"]
