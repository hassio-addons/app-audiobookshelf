ARG BUILD_FROM=ghcr.io/hassio-addons/base:22.1.1
ARG AUDIOBOOKSHELF_VERSION="3.0.1"
ARG NUSQLITE3_VERSION="1.2"

# The web client is a Next.js application with a repository and releases of its
# own. Every version of the server names the release of the client that belongs
# to it, and comes with the script that fetches it, prebuilt.
#
# What comes out is JavaScript, without anything native in it, which is the
# same whatever it is fetched on. So this stage is pinned to the machine doing
# the building.
# hadolint ignore=DL3029
FROM --platform=${BUILDPLATFORM} node:24 AS client
ARG AUDIOBOOKSHELF_VERSION

WORKDIR /usr/src/audiobookshelf

# The address a client is served from is fixed in its files, with a script that
# comes with it to set it. There are two copies here, since there are two such
# addresses: the root for the published port, which is settled right away, and
# the Ingress path, which is only known once this app is installed. That one is
# set when the app starts, see the "ingress-client" service. What the two have
# in common is only there once.
RUN \
    curl -J -L -o /tmp/audiobookshelf.tar.gz \
        "https://github.com/advplyr/audiobookshelf/archive/v${AUDIOBOOKSHELF_VERSION}.tar.gz" \
    && tar zxf /tmp/audiobookshelf.tar.gz --strip 1 -C /usr/src/audiobookshelf \
    \
    && node scripts/fetch-client-react-runtime.js --out /out/client \
    \
    && mkdir /out/ingress-client \
    && cp -R \
        /out/client/.next \
        /out/client/next.config.mjs \
        /out/client/package.json \
        /out/client/scripts \
        /out/ingress-client/ \
    && ln -s ../client/node_modules /out/ingress-client/node_modules \
    && ln -s ../client/public /out/ingress-client/public \
    \
    && node --input-type=module --eval " \
        const client = await import('/out/client/scripts/rewriteBuildBasePath.mjs'); \
        if (!client.rewriteBuildBasePath('/out/client/.next', '')) { \
            throw new Error('Could not set the address of the client'); \
        }"

# The server pulls in a native module, which has to be compiled against the
# same Node that ends up running it. So this stage follows the target and
# builds on the app image rather than on a Node image of its own.
# hadolint ignore=DL3006
FROM ${BUILD_FROM} AS server
ARG AUDIOBOOKSHELF_VERSION
ARG NUSQLITE3_VERSION
ARG BUILD_ARCH

# Set shell
SHELL ["/bin/bash", "-o", "pipefail", "-c"]

ENV NODE_ENV=production

WORKDIR /usr/src/audiobookshelf

COPY patches /patches

# Installed rather than clean installed, because "npm ci" refuses this lock
# file. It carries a reference to fsevents without an entry to go with it,
# which is what npm writes when the lock is made anywhere other than macOS, and
# newer npm than upstream builds with treats that as out of sync. It is reached
# only through nodemon, which is not installed here anyway. What comes out is
# the same tree either way: every one of the 272 packages in the lock is
# installed at the version the lock names, and nothing outside it is added.
#
# Full text search over anything that is not plain ASCII goes through the
# nunicode extension. Audiobookshelf downloads it at runtime when it is
# missing, which an app has no business doing, so it is fetched here and
# pointed at with NUSQLITE3_PATH instead.
RUN \
    apk add --no-cache \
        build-base=0.5-r4 \
        nodejs=26.15.1-r0 \
        npm=12.2.3-r0 \
        python3=3.14.11-r0 \
        unzip=6.0-r16 \
    \
    && curl -J -L -o /tmp/audiobookshelf.tar.gz \
        "https://github.com/advplyr/audiobookshelf/archive/v${AUDIOBOOKSHELF_VERSION}.tar.gz" \
    && tar zxf /tmp/audiobookshelf.tar.gz --strip 1 -C /usr/src/audiobookshelf \
    \
    && patch -p1 < /patches/node-26-slowbuffer.patch \
    \
    && npm install --include=dev --no-audit --no-fund \
    && npm run build:server \
    && rm -r dist-server/test dist-server/.tsbuildinfo \
    && npm prune --omit=dev --no-audit --no-fund \
    \
    # Node 26 dropped SlowBuffer, which buffer-equal-constant-time still reaches
    # for the moment it is loaded. It is abandoned, so there is no release to
    # move to, and it sits below both copies of jwa that sign the login tokens:
    # the one from npm and the one Audiobookshelf bundles. Falling back to Buffer
    # is all it takes. Loading both is what makes a regression here fail the build
    # rather than the app at startup.
    && sed -i "s/require('buffer').SlowBuffer;/require('buffer').SlowBuffer || Buffer;/" \
        node_modules/buffer-equal-constant-time/index.js \
        server/libs/jwa/buffer-equal-constant-time/index.js \
    && node -e "require('jsonwebtoken'); require('./server/libs/jwa')" \
    \
    && if [[ "${BUILD_ARCH}" = "aarch64" ]]; then ARCH="arm64"; fi \
    && if [[ "${BUILD_ARCH}" = "amd64" ]]; then ARCH="x64"; fi \
    \
    && curl -J -L -o /tmp/libnusqlite3.zip \
        "https://github.com/mikiher/nunicode-sqlite/releases/download/v${NUSQLITE3_VERSION}/libnusqlite3-linux-musl-${ARCH}.zip" \
    && unzip -q /tmp/libnusqlite3.zip -d /usr/local/lib/nusqlite3

# hadolint ignore=DL3006
FROM ${BUILD_FROM}

# Set shell
SHELL ["/bin/bash", "-o", "pipefail", "-c"]

# ffmpeg does the transcoding and, as ffprobe, reads the durations and chapters
# out of the files during a scan. NGINX faces Ingress and the network;
# Audiobookshelf itself only ever listens on loopback.
RUN \
    apk add --no-cache \
        ffmpeg=9.1-r0 \
        nginx=1.30.9-r0 \
        nodejs=26.15.1-r0 \
    \
    && rm -f -r \
        /etc/nginx \
        /tmp/*

COPY --from=server /usr/src/audiobookshelf/package.json /opt/audiobookshelf/package.json
COPY --from=server /usr/src/audiobookshelf/dist-server /opt/audiobookshelf/dist-server
COPY --from=server /usr/src/audiobookshelf/node_modules /opt/audiobookshelf/node_modules
COPY --from=server /usr/local/lib/nusqlite3 /usr/local/lib/nusqlite3
COPY --from=client /out/client /opt/audiobookshelf/client
COPY --from=client /out/ingress-client /opt/audiobookshelf/ingress-client

# Copy root filesystem
COPY rootfs /

# Health check
HEALTHCHECK \
    CMD curl --silent --fail http://127.0.0.1:49000/status || exit 1

# Build arguments
ARG BUILD_ARCH
ARG BUILD_DATE
ARG BUILD_DESCRIPTION
ARG BUILD_NAME
ARG BUILD_REF
ARG BUILD_REPOSITORY
ARG BUILD_VERSION

# Labels
LABEL \
    io.hass.name="${BUILD_NAME}" \
    io.hass.description="${BUILD_DESCRIPTION}" \
    io.hass.arch="${BUILD_ARCH}" \
    io.hass.type="addon" \
    io.hass.version=${BUILD_VERSION} \
    maintainer="Franck Nijhof <opensource@frenck.dev>" \
    org.opencontainers.image.title="${BUILD_NAME}" \
    org.opencontainers.image.description="${BUILD_DESCRIPTION}" \
    org.opencontainers.image.vendor="Home Assistant Community Apps" \
    org.opencontainers.image.authors="Franck Nijhof <opensource@frenck.dev>" \
    org.opencontainers.image.licenses="MIT" \
    org.opencontainers.image.url="https://frenck.dev/home-assistant-apps" \
    org.opencontainers.image.source="https://github.com/${BUILD_REPOSITORY}" \
    org.opencontainers.image.documentation="https://github.com/${BUILD_REPOSITORY}/blob/main/README.md" \
    org.opencontainers.image.created=${BUILD_DATE} \
    org.opencontainers.image.revision=${BUILD_REF} \
    org.opencontainers.image.version=${BUILD_VERSION}
