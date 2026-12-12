#!/usr/bin/env node
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const STATIONS_PATH = path.resolve(__dirname, '..', 'shared', 'stations.json');

const TIMEOUT_MS = Number(process.env.PROBE_TIMEOUT_MS) || 8000;
const CONCURRENCY = Number(process.env.PROBE_CONCURRENCY) || 12;

async function probeUrl(url) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  try {
    const res = await fetch(url, {
      method: 'GET',
      signal: controller.signal,
      redirect: 'follow',
      headers: {
        'User-Agent': 'XinghaiFM-StreamProbe/1.0',
        Accept: '*/*',
      },
    });
    await res.body?.cancel().catch(() => {});
    return { ok: res.ok, status: res.status };
  } catch (err) {
    return { ok: false, status: err?.name === 'AbortError' ? 'TIMEOUT' : 'ERR' };
  } finally {
    clearTimeout(timer);
  }
}

async function runPool(items, worker, limit) {
  const results = new Array(items.length);
  let cursor = 0;

  async function next() {
    while (cursor < items.length) {
      const idx = cursor++;
      results[idx] = await worker(items[idx], idx);
    }
  }

  await Promise.all(Array.from({ length: Math.min(limit, items.length) }, () => next()));
  return results;
}

const stations = JSON.parse(fs.readFileSync(STATIONS_PATH, 'utf8'));
console.log(`Probing ${stations.length} stations (timeout=${TIMEOUT_MS}ms, concurrency=${CONCURRENCY})...`);

const report = await runPool(
  stations,
  async (s) => {
    const primary = await probeUrl(s.streamUrl);
    let fallback = null;
    if (!primary.ok && s.fallbackUrl) {
      fallback = await probeUrl(s.fallbackUrl);
    }
    const usable = primary.ok || Boolean(fallback?.ok);
    return {
      id: s.id,
      name: s.name,
      region: s.region,
      primaryStatus: primary.status,
      fallbackStatus: fallback ? fallback.status : null,
      usable,
    };
  },
  CONCURRENCY
);

const okCount = report.filter((r) => r.usable).length;
const unreachable = report.filter((r) => !r.usable);
console.log(`Summary: ${okCount}/${report.length} reachable, ${unreachable.length} unreachable.`);

if (unreachable.length > 0) {
  console.log('\nUnreachable from this runner (note: geo-restricted/CN CDN stations may fail outside target regions):');
  for (const item of unreachable) {
    console.log(
      ` - [${item.region}] ${item.id} (${item.name}): primary=${item.primaryStatus}${
        item.fallbackStatus ? `, fallback=${item.fallbackStatus}` : ''
      }`
    );
  }
}
