# syntax=docker/dockerfile:1
# Image chung cho hai frontend Vite (kiosk, web-portal).
# Build context là repository root để dùng chung docs/design/tokens.css.

# ---------- build ----------
FROM node:22-alpine AS build
WORKDIR /app

ARG APP_DIR=code/kiosk
COPY ${APP_DIR}/package.json ${APP_DIR}/package-lock.json ./
RUN npm ci --no-audit --no-fund

# Copy source của app đang build và Design Tokens dùng chung của repository.
COPY ${APP_DIR}/ ./
COPY docs/design/tokens.css /docs/design/tokens.css

# Biến VITE_* được Vite nhúng lúc build. Giá trị demo là công khai;
# không truyền secret thật vì chúng sẽ nằm trong bundle JS.
ARG VITE_KIOSK_KEY=""
ARG VITE_GATE_ID=""
ARG VITE_DIRECTION="IN"
ARG VITE_KIOSK_ID="BD-K01"
ENV VITE_KIOSK_KEY=$VITE_KIOSK_KEY \
    VITE_GATE_ID=$VITE_GATE_ID \
    VITE_DIRECTION=$VITE_DIRECTION \
    VITE_KIOSK_ID=$VITE_KIOSK_ID

RUN npm run build

# ---------- run ----------
FROM nginx:1.27-alpine
COPY --from=build /app/dist /usr/share/nginx/html
# SPA: đường dẫn lạ trả index.html. index.html và service worker không cache để PWA nhận bản mới.
COPY <<'EOF' /etc/nginx/conf.d/default.conf
server {
    listen 80;
    server_name _;
    root /usr/share/nginx/html;

    location / {
        try_files $uri $uri/ /index.html;
    }
    location = /index.html {
        add_header Cache-Control "no-cache";
    }
    location ~* ^/(sw\.js|registerSW\.js|workbox-[^/]+\.js|manifest\.webmanifest)$ {
        add_header Cache-Control "no-cache";
    }
}
EOF
EXPOSE 80
