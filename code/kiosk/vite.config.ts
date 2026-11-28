import { existsSync, readFileSync } from "node:fs";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";
import { VitePWA } from "vite-plugin-pwa";

const projectDir = fileURLToPath(new URL(".", import.meta.url));
const certDir = resolve(projectDir, "certs");
const certFile = resolve(certDir, "localhost.pem");
const keyFile = resolve(certDir, "localhost-key.pem");

const hasLocalCertificate = existsSync(certFile) && existsSync(keyFile);

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    VitePWA({
      registerType: "autoUpdate",
      includeAssets: [],
      manifest: {
        name: "TMC Attendance Kiosk",
        short_name: "TMC Kiosk",
        description: "Ứng dụng kiosk chấm công TMC",
        theme_color: "#15181b",
        background_color: "#15181b",
        display: "standalone",
        orientation: "any",
        start_url: "/",
        scope: "/",
        icons: [
          { src: "/pwa.svg", sizes: "any", type: "image/svg+xml", purpose: "any maskable" }
        ]
      },
      devOptions: {
        enabled: false
      }
    })
  ],
  server: {
    host: "0.0.0.0",
    port: 5174,
    strictPort: true,
    ...(hasLocalCertificate
      ? {
          https: {
            cert: readFileSync(certFile),
            key: readFileSync(keyFile)
          }
        }
      : {}),
    proxy: {
      "/api": {
        target: "http://localhost:8080",
        changeOrigin: true
      },
      "/gates": {
        target: "http://localhost:8081",
        changeOrigin: true
      }
    }
  },
  preview: {
    host: "0.0.0.0",
    port: 4174,
    strictPort: true
  }
});
