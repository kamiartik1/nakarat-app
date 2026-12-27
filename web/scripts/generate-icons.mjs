import { mkdir, writeFile } from "node:fs/promises";
import path from "node:path";
import sharp from "sharp";

const svg = (size) => `<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 512 512">
  <rect width="512" height="512" rx="96" fill="#0E0C15"/>
  <circle cx="256" cy="256" r="188" fill="#14111c"/>
  <circle cx="256" cy="256" r="188" fill="none" stroke="#E63956" stroke-width="10"/>
  <circle cx="256" cy="256" r="164" fill="none" stroke="#2a2233" stroke-width="3"/>
  <circle cx="256" cy="256" r="146" fill="none" stroke="#2a2233" stroke-width="3"/>
  <circle cx="256" cy="256" r="128" fill="none" stroke="#2a2233" stroke-width="3"/>
  <circle cx="256" cy="256" r="110" fill="none" stroke="#3a2d28" stroke-width="3"/>
  <circle cx="256" cy="256" r="92" fill="none" stroke="#E63956" stroke-width="8"/>
  <circle cx="256" cy="256" r="74" fill="#E63956"/>
  <text x="256" y="278" text-anchor="middle" font-family="DejaVu Sans, Arial, sans-serif" font-size="78" font-weight="800" fill="#FAF6F0">N</text>
</svg>`;

async function writePng(file, size) {
  const png = await sharp(Buffer.from(svg(size))).resize(size, size).png().toBuffer();
  await writeFile(file, png);
}

const root = path.resolve(process.cwd(), "public");
await mkdir(path.join(root, "icons"), { recursive: true });
await writePng(path.join(root, "apple-touch-icon.png"), 180);
await writePng(path.join(root, "icons", "icon-192.png"), 192);
await writePng(path.join(root, "icons", "icon-512.png"), 512);
console.log("icons written");
