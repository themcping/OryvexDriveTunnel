# syntax=docker/dockerfile:1

ARG GO_VERSION=1.26
ARG VERSION=dev

FROM golang:${GO_VERSION}-alpine AS builder
ENV GOTOOLCHAIN=auto
WORKDIR /src

RUN apk add --no-cache ca-certificates git

COPY go.mod go.sum ./
RUN go mod download

COPY cmd/ ./cmd/
COPY internal/ ./internal/
COPY VERSION ./

ARG VERSION
RUN set -eu; \
    APP_VER="${VERSION}"; \
    if [ "${APP_VER}" = "dev" ] && [ -f VERSION ]; then \
      APP_VER="v$(cat VERSION | tr -d '[:space:]')"; \
    fi; \
    CGO_ENABLED=0 go build -trimpath \
      -ldflags "-s -w -X main.version=${APP_VER}" \
      -o /out/oryvexdt ./cmd/oryvexdt

FROM alpine:3.21
LABEL org.opencontainers.image.title="Oryvex DriveTunnel Exit" \
      org.opencontainers.image.description="Encrypted Google Drive tunnel exit server by Muvixo" \
      org.opencontainers.image.source="https://github.com/Muvixo/OryvexDriveTunnel" \
      org.opencontainers.image.authors="Muvixo"

RUN apk add --no-cache ca-certificates tzdata \
 && addgroup -g 10001 -S oryvexdt \
 && adduser -u 10001 -S -G oryvexdt -h /data oryvexdt \
 && mkdir -p /data \
 && chown -R oryvexdt:oryvexdt /data

COPY --from=builder /out/oryvexdt /usr/local/bin/oryvexdt
COPY deploy/docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN chmod 0755 /usr/local/bin/oryvexdt /usr/local/bin/docker-entrypoint.sh

USER oryvexdt
WORKDIR /data
EXPOSE 8080

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
