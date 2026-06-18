import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import path from "node:path";

// In dev, /api requests proxy to the FastAPI server.
// Change target if your server runs elsewhere.
export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
      "@":              path.resolve(__dirname, "src"),
      "@ragini/shared": path.resolve(__dirname, "../shared/src"),
    },
  },
  server: {
    port: 3000,
    // Allow access over a Tailscale MagicDNS name
    // (e.g. http://ragini-server.tailxxxx.ts.net:3000). Vite otherwise
    // rejects requests whose Host header it doesn't recognise.
    allowedHosts: [".ts.net"],
    proxy: {
      "/api": {
        target: "http://127.0.0.1:8000",
        changeOrigin: true,
        rewrite: (p) => p.replace(/^\/api/, ""),
      },
    },
  },
});
