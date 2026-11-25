# syntax=docker/dockerfile:1
# Image chung cho hai frontend Vite (kiosk, web-portal), do infra (T46) giữ để không phải thêm file vào
# thư mục app của người khác. Compose build với context = ../kiosk hoặc ../web-portal và file này.
# Yêu cầu với app: có package-lock.json và script "build" ra dist/ (Vite mặc định).
# Bỏ qua file: Dockerfile.dockerignore cạnh file này (BuildKit), loại node_modules, dist, certs, .env*.

# ---------- build ----------
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .

# Biến VITE_* được Vite nhúng lúc build (kiosk đọc VITE_KIOSK_KEY, VITE_GATE_ID, VITE_DIRECTION).
# Giá trị demo công khai lấy từ db/dev; không truyền secret thật qua đây vì nó nằm trong bundle JS.
ARG VITE_KIOSK_KEY=""
ARG VITE_GATE_ID=""
ARG VITE_DIRECTION="IN"
ENV VITE_KIOSK_KEY=$VITE_KIOSK_KEY \
    VITE_GATE_ID=$VITE_GATE_ID \
    VITE_DIRECTION=$VITE_DIRECTION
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
