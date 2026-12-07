import fs from "node:fs";
import path from "node:path";

const rootDir = process.cwd();
const webDir = path.join(rootDir, "web");
const distDir = path.join(rootDir, "dist");

fs.rmSync(distDir, { recursive: true, force: true });
fs.mkdirSync(distDir, { recursive: true });

if (!fs.existsSync(webDir)) {
  throw new Error(`Missing web source directory at ${webDir}`);
}

for (const entry of fs.readdirSync(webDir, { withFileTypes: true })) {
  const srcPath = path.join(webDir, entry.name);
  const destPath = path.join(distDir, entry.name);
  if (entry.isDirectory()) {
    fs.cpSync(srcPath, destPath, { recursive: true });
  } else {
    fs.copyFileSync(srcPath, destPath);
  }
}

// Provide 404.html fallback for Cloudflare Pages SPA compatibility without redirect loops
const indexHtmlPath = path.join(distDir, "index.html");
if (!fs.existsSync(indexHtmlPath)) {
  throw new Error("Missing web/index.html");
}
fs.copyFileSync(indexHtmlPath, path.join(distDir, "404.html"));

// Security & framing headers respected by both Cloudflare Pages and Workers Assets
// Allow embedding on kangbas.my.id (and subdomains/Cloudflare previews) via CSP frame-ancestors instead of X-Frame-Options: SAMEORIGIN
const headersContent = `/*
  X-Content-Type-Options: nosniff
  Content-Security-Policy: frame-ancestors 'self' https: http://localhost:* http://127.0.0.1:*
  Permissions-Policy: clipboard-write=*, autoplay=*
  Referrer-Policy: strict-origin-when-cross-origin
  Cross-Origin-Opener-Policy: same-origin-allow-popups
`;
fs.writeFileSync(path.join(distDir, "_headers"), headersContent, "utf8");

console.log(`Cloudflare bundle built cleanly in ${distDir}`);
