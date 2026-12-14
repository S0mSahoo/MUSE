FROM golang:1.27-alpine AS build
WORKDIR /src
COPY server/go.mod server/go.sum ./
RUN go mod download
COPY server/ ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/muse-party-server .

FROM alpine:3.24
RUN apk add --no-cache ca-certificates \
    && addgroup -S -g 10001 muse \
    && adduser -S -D -H -u 10001 -G muse muse
WORKDIR /app
COPY --from=build --chown=10001:10001 /out/muse-party-server /app/muse-party-server
ENV PORT=8080
EXPOSE 8080
USER 10001:10001
CMD ["/app/muse-party-server"]
