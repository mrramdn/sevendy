# Sevendy's server: one static binary on distroless, running as a non-root user.
# The counters live in the /data volume (one file, one process per file).
FROM golang:1.27-alpine AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY *.go ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/sevendy-server . \
 && mkdir /out/data

FROM gcr.io/distroless/static-debian13:nonroot
COPY --from=build /out/sevendy-server /sevendy-server
# A new named volume copies this directory, so the non-root user owns /data.
COPY --from=build --chown=nonroot:nonroot /out/data /data
ENV APP_ADDR=0.0.0.0:8080 DATA_DIR=/data
EXPOSE 8080
VOLUME /data
USER nonroot
HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 CMD ["/sevendy-server", "health"]
ENTRYPOINT ["/sevendy-server"]
