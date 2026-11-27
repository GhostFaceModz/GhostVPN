# Tooling image for `server/tests/run-tests.sh`.
# The repo is mounted at /work; this image does not copy it.
FROM ubuntu:24.04

RUN apt-get update \
  && apt-get install -y --no-install-recommends \
    bash \
    ca-certificates \
    openssl \
    python3 \
    python3-bcrypt \
    shellcheck \
  && rm -rf /var/lib/apt/lists/*

WORKDIR /work
CMD ["bash", "server/tests/run-tests.sh"]
