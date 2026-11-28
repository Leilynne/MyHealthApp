FROM docker:29.9.3-cli AS docker-cli
FROM node:22-bookworm-slim
COPY --from=docker-cli /usr/local/bin/docker /usr/local/bin/docker
RUN apt-get update && apt-get install --yes --no-install-recommends \
    bash ca-certificates curl git python3 tar coreutils \
    && rm -rf /var/lib/apt/lists/*
