#!/usr/bin/env node
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');

const STATIONS_JSON_PATH = path.join(ROOT, 'shared', 'stations.json');
const WEB_TARGET_PATH = path.join(ROOT, 'src', 'data', 'stationSeeds.ts');
const ANDROID_TARGET_PATH = path.join(
  ROOT,
  'android',
  'app',
  'src',
  'main',
  'java',
  'com',
  'xinghaifm',
  'radio',
  'data',
  'StationCatalog.kt'
);

const REGION_TO_KT = {
  mainland: 'RegionCode.MAINLAND',
  hongkong: 'RegionCode.HONGKONG',
  taiwan: 'RegionCode.TAIWAN',
  southeast_asia: 'RegionCode.SOUTHEAST_ASIA',
  americas_oceania: 'RegionCode.AMERICAS_OCEANIA',
  europe_americas: 'RegionCode.EUROPE_AMERICAS',
  global_net: 'RegionCode.GLOBAL_NET',
  news: 'RegionCode.NEWS',
};

const GENRE_TO_KT = {
  pop: 'GenreCategory.POP',
  cantopop: 'GenreCategory.CANTOPOP',
  classic: 'GenreCategory.CLASSIC',
  indie: 'GenreCategory.INDIE',
  jazz: 'GenreCategory.JAZZ',
  guofeng: 'GenreCategory.GUOFENG',
  news: 'GenreCategory.NEWS',
};

function escapeTsString(str) {
  return String(str)
    .replace(/\\/g, '\\\\')
    .replace(/'/g, "\\'")
    .replace(/\r?\n/g, ' ');
}

function escapeKtString(str) {
  return String(str)
    .replace(/\\/g, '\\\\')
    .replace(/"/g, '\\"')
    .replace(/\$/g, '\\$')
    .replace(/\r?\n/g, ' ');
}

function formatFloatKt(num) {
  const str = Number(num).toString();
  return `${str}f`;
}

function validateStations(stations) {
  if (!Array.isArray(stations) || stations.length === 0) {
    throw new Error('shared/stations.json must be a non-empty array');
  }
  const seenIds = new Set();
  const seenFrequencies = new Set();
  const seenFreqNums = new Set();
  for (const s of stations) {
    if (!s.id || typeof s.id !== 'string') throw new Error('Station missing string id');
    if (seenIds.has(s.id)) throw new Error(`Duplicate station id: ${s.id}`);
    seenIds.add(s.id);
    if (!s.frequency || typeof s.frequency !== 'string') {
      throw new Error(`Station ${s.id} missing string frequency`);
    }
    if (seenFrequencies.has(s.frequency)) {
      throw new Error(`Duplicate station frequency "${s.frequency}" on ${s.id}`);
    }
    seenFrequencies.add(s.frequency);
    const freqNum = Number(s.frequencyNum);
    if (!Number.isFinite(freqNum)) {
      throw new Error(`Station ${s.id} invalid frequencyNum: ${s.frequencyNum}`);
    }
    const freqKey = freqNum.toFixed(1);
    if (seenFreqNums.has(freqKey)) {
      throw new Error(`Duplicate station frequencyNum ${freqKey} on ${s.id}`);
    }
    seenFreqNums.add(freqKey);
    if (!REGION_TO_KT[s.region]) throw new Error(`Unknown region "${s.region}" on ${s.id}`);
    if (!GENRE_TO_KT[s.genre]) throw new Error(`Unknown genre "${s.genre}" on ${s.id}`);
    if (!s.streamUrl || typeof s.streamUrl !== 'string') {
      throw new Error(`Station ${s.id} missing streamUrl`);
    }
  }
}

function renderWebTs(stations) {
  const lines = [
    '// AUTO-GENERATED from shared/stations.json — run `npm run sync:stations` after editing.',
    "import type { RadioStation } from '../types/radio.ts';",
    '',
    'export const CURATED_STATIONS: RadioStation[] = [',
  ];

  for (const s of stations) {
    lines.push('  {');
    lines.push(`    id: '${escapeTsString(s.id)}',`);
    lines.push(`    name: '${escapeTsString(s.name)}',`);
    lines.push(`    subtitle: '${escapeTsString(s.subtitle)}',`);
    lines.push(`    frequency: '${escapeTsString(s.frequency)}',`);
    lines.push(`    frequencyNum: ${Number(s.frequencyNum)},`);
    lines.push(`    region: '${escapeTsString(s.region)}',`);
    lines.push(`    regionLabel: '${escapeTsString(s.regionLabel)}',`);
    lines.push(`    city: '${escapeTsString(s.city)}',`);
    lines.push(`    genre: '${escapeTsString(s.genre)}',`);
    lines.push(`    genreLabel: '${escapeTsString(s.genreLabel)}',`);
    lines.push(`    language: '${escapeTsString(s.language)}',`);
    lines.push(`    streamUrl: '${escapeTsString(s.streamUrl)}',`);
    if (s.fallbackUrl) lines.push(`    fallbackUrl: '${escapeTsString(s.fallbackUrl)}',`);
    if (s.fallbackCodec) lines.push(`    fallbackCodec: '${escapeTsString(s.fallbackCodec)}',`);
    if (typeof s.fallbackBitrate === 'number') {
      lines.push(`    fallbackBitrate: ${s.fallbackBitrate},`);
    }
    if (typeof s.fallbackIsHls === 'boolean') {
      lines.push(`    fallbackIsHls: ${s.fallbackIsHls},`);
    }
    if (typeof s.isHls === 'boolean') lines.push(`    isHls: ${s.isHls},`);
    if (typeof s.requiresProxy === 'boolean') lines.push(`    requiresProxy: ${s.requiresProxy},`);
    lines.push(`    codec: '${escapeTsString(s.codec)}',`);
    lines.push(`    bitrate: ${Number(s.bitrate)},`);
    lines.push(`    description: '${escapeTsString(s.description)}',`);
    lines.push(`    currentProgram: '${escapeTsString(s.currentProgram)}',`);
    if (s.artworkKey) lines.push(`    artworkKey: '${escapeTsString(s.artworkKey)}',`);
    if (typeof s.featured === 'boolean') lines.push(`    featured: ${s.featured},`);
    lines.push(`    source: '${escapeTsString(s.source || 'curated')}',`);
    lines.push('    schedule: [');
    for (const slot of s.schedule || []) {
      lines.push(
        `      { time: '${escapeTsString(slot.time)}', title: '${escapeTsString(slot.title)}', host: '${escapeTsString(slot.host)}' },`
      );
    }
    lines.push('    ],');
    lines.push('  },');
  }

  lines.push('];');
  lines.push('');
  return lines.join('\n');
}

function renderKotlinStation(s) {
  const lines = [
    '        RadioStation(',
    `            id = "${escapeKtString(s.id)}",`,
    `            name = "${escapeKtString(s.name)}",`,
    `            subtitle = "${escapeKtString(s.subtitle)}",`,
    `            frequency = "${escapeKtString(s.frequency)}",`,
    `            frequencyNum = ${formatFloatKt(s.frequencyNum)},`,
    `            region = ${REGION_TO_KT[s.region]},`,
    `            city = "${escapeKtString(s.city)}",`,
    `            genre = ${GENRE_TO_KT[s.genre]},`,
    `            language = "${escapeKtString(s.language)}",`,
    `            streamUrl = "${escapeKtString(s.streamUrl)}",`,
  ];
  if (s.fallbackUrl) lines.push(`            fallbackUrl = "${escapeKtString(s.fallbackUrl)}",`);
  if (s.fallbackCodec) lines.push(`            fallbackCodec = "${escapeKtString(s.fallbackCodec)}",`);
  if (typeof s.fallbackBitrate === 'number') {
    lines.push(`            fallbackBitrate = ${s.fallbackBitrate},`);
  }
  if (typeof s.fallbackIsHls === 'boolean') {
    lines.push(`            fallbackIsHls = ${s.fallbackIsHls},`);
  }
  lines.push(`            isHls = ${Boolean(s.isHls)},`);
  lines.push(`            codec = "${escapeKtString(s.codec)}",`);
  lines.push(`            bitrate = ${Number(s.bitrate)},`);
  lines.push(`            description = "${escapeKtString(s.description)}",`);
  lines.push(`            currentProgram = "${escapeKtString(s.currentProgram)}",`);
  if (s.artworkKey) lines.push(`            artworkKey = "${escapeKtString(s.artworkKey)}",`);
  lines.push(`            featured = ${Boolean(s.featured)},`);
  lines.push('            schedule = listOf(');
  for (const slot of s.schedule || []) {
    lines.push(
      `                ProgramSlot("${escapeKtString(slot.time)}", "${escapeKtString(slot.title)}", "${escapeKtString(slot.host)}"),`
    );
  }
  lines.push('            ),');
  lines.push('        ),');
  return lines.join('\n');
}

function renderKotlinCatalog(stations) {
  const chunkSize = Math.ceil(stations.length / 3);
  const chunks = [
    stations.slice(0, chunkSize),
    stations.slice(chunkSize, chunkSize * 2),
    stations.slice(chunkSize * 2),
  ];

  const lines = [
    '// AUTO-GENERATED from shared/stations.json — run `npm run sync:stations` after editing.',
    'package com.xinghaifm.radio.data',
    '',
    'import com.xinghaifm.radio.model.GenreCategory',
    'import com.xinghaifm.radio.model.ProgramSlot',
    'import com.xinghaifm.radio.model.RadioStation',
    'import com.xinghaifm.radio.model.RegionCode',
    '',
    'object StationCatalog {',
    '    val curatedStations: List<RadioStation> by lazy {',
    '        chunk1() + chunk2() + chunk3()',
    '    }',
    '',
  ];

  chunks.forEach((chunk, index) => {
    lines.push(`    private fun chunk${index + 1}(): List<RadioStation> = listOf(`);
    for (const s of chunk) {
      lines.push(renderKotlinStation(s));
    }
    lines.push('    )');
    lines.push('');
  });

  lines.push('}');
  lines.push('');
  return lines.join('\n');
}

const isCheckMode = process.argv.includes('--check');
const stations = JSON.parse(fs.readFileSync(STATIONS_JSON_PATH, 'utf8'));
validateStations(stations);

const expectedWeb = renderWebTs(stations);
const expectedKotlin = renderKotlinCatalog(stations);

if (isCheckMode) {
  const actualWeb = fs.existsSync(WEB_TARGET_PATH) ? fs.readFileSync(WEB_TARGET_PATH, 'utf8') : '';
  const actualKotlin = fs.existsSync(ANDROID_TARGET_PATH)
    ? fs.readFileSync(ANDROID_TARGET_PATH, 'utf8')
    : '';
  const mismatches = [];
  if (actualWeb !== expectedWeb) mismatches.push('src/data/stationSeeds.ts');
  if (actualKotlin !== expectedKotlin) {
    mismatches.push('android/app/src/main/java/com/xinghaifm/radio/data/StationCatalog.kt');
  }
  if (mismatches.length > 0) {
    console.error(
      `Station catalog out of sync with shared/stations.json: ${mismatches.join(', ')}. Run \`npm run sync:stations\`.`
    );
    process.exit(1);
  }
  console.log(`Station catalog verified: ${stations.length} stations in 1:1 sync across Web & Android.`);
} else {
  fs.writeFileSync(WEB_TARGET_PATH, expectedWeb, 'utf8');
  fs.writeFileSync(ANDROID_TARGET_PATH, expectedKotlin, 'utf8');
  console.log(`Synced ${stations.length} stations to Web (stationSeeds.ts) and Android (StationCatalog.kt).`);
}
