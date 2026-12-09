import type { RadioStation } from '../types/radio.ts';

export const HERO_STUDIO_IMAGE = '/src/assets/images/hero_broadcast_studio_1796082508697.jpg';

export const STATION_ARTWORK_MAP: Record<string, string> = {
  beijing: '/src/assets/images/station_beijing_nights_1796082509263.jpg',
  hongkong: '/src/assets/images/station_hongkong_neon_1796082509435.jpg',
  taipei: '/src/assets/images/station_taipei_vinyl_1796082509372.jpg',
  shanghai: '/src/assets/images/station_shanghai_jazz_1796082509447.jpg',
  guofeng: '/src/assets/images/station_guofeng_courtyard_1796082509950.jpg',
  guangzhou: '/src/assets/images/cover_canton_river_1796234820394.jpg',
  macau: '/src/assets/images/cover_macau_1796234818667.jpg',
  singapore: '/src/assets/images/cover_singapore_1796234819038.jpg',
  kualalumpur: '/src/assets/images/cover_kuala_lumpur_1796234820027.jpg',
  northamerica: '/src/assets/images/cover_north_america_1796234819420.jpg',
  sydney: '/src/assets/images/cover_sydney_harbour_1796234820471.jpg',
  studio: HERO_STUDIO_IMAGE,
};

export function resolveStationArtworkUrl(station: RadioStation): string {
  if (station.artworkKey && STATION_ARTWORK_MAP[station.artworkKey]) {
    return STATION_ARTWORK_MAP[station.artworkKey];
  }

  const city = station.city.toLowerCase();
  const name = station.name.toLowerCase();

  if (city.includes('北京') || city.includes('beijing')) return STATION_ARTWORK_MAP.beijing;
  if (city.includes('上海') || city.includes('shanghai')) return STATION_ARTWORK_MAP.shanghai;
  if (
    city.includes('杭州') ||
    city.includes('苏州') ||
    city.includes('安徽') ||
    station.genre === 'guofeng'
  ) {
    return STATION_ARTWORK_MAP.guofeng;
  }
  if (
    city.includes('广州') ||
    city.includes('广东') ||
    city.includes('深圳') ||
    city.includes('kwangtung') ||
    city.includes('成都')
  ) {
    return STATION_ARTWORK_MAP.guangzhou;
  }
  if (city.includes('香港') || city.includes('hong kong') || station.region === 'hongkong') {
    return STATION_ARTWORK_MAP.hongkong;
  }
  if (
    city.includes('台北') ||
    city.includes('台中') ||
    city.includes('桃园') ||
    city.includes('taipei') ||
    station.region === 'taiwan'
  ) {
    return STATION_ARTWORK_MAP.taipei;
  }
  if (city.includes('澳门') || station.region === 'macau') return STATION_ARTWORK_MAP.macau;
  if (city.includes('新加坡') || city.includes('singapore')) return STATION_ARTWORK_MAP.singapore;
  if (city.includes('吉隆坡') || city.includes('马来西亚') || city.includes('bidayuh')) {
    return STATION_ARTWORK_MAP.kualalumpur;
  }
  if (
    city.includes('悉尼') ||
    city.includes('澳洲') ||
    city.includes('奥克兰') ||
    city.includes('新西兰') ||
    name.includes('sydney') ||
    name.includes('melbourne') ||
    name.includes('auckland')
  ) {
    return STATION_ARTWORK_MAP.sydney;
  }
  if (
    city.includes('温哥华') ||
    city.includes('多伦多') ||
    city.includes('加拿大') ||
    city.includes('美国') ||
    city.includes('纽约') ||
    city.includes('旧金山') ||
    city.includes('california') ||
    city.includes('new york') ||
    city.includes('british columbia') ||
    station.region === 'americas_oceania'
  ) {
    return STATION_ARTWORK_MAP.northamerica;
  }
  if (station.region === 'southeast_asia') return STATION_ARTWORK_MAP.singapore;
  if (station.region === 'mainland') return STATION_ARTWORK_MAP.beijing;

  return STATION_ARTWORK_MAP.studio;
}
