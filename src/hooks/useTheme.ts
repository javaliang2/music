import { useCallback, useEffect, useState } from 'react';

export type AppTheme = 'light' | 'dark';
export type ThemePreference = 'light' | 'dark' | 'system';

const STORAGE_KEY = 'xinghai_theme';
const ECO_GLASS_STORAGE_KEY = 'xinghai_eco_glass';

function getInitialPreference(): ThemePreference {
  if (typeof window === 'undefined') return 'system';
  try {
    const saved = localStorage.getItem(STORAGE_KEY);
    if (saved === 'light' || saved === 'dark' || saved === 'system') {
      return saved;
    }
  } catch {
    // Ignore storage errors
  }
  return 'system';
}

function getInitialEcoGlass(): boolean {
  if (typeof window === 'undefined') return false;
  try {
    return localStorage.getItem(ECO_GLASS_STORAGE_KEY) === '1';
  } catch {
    return false;
  }
}

function getSystemPrefersDark(): boolean {
  if (typeof window === 'undefined' || !window.matchMedia) return true;
  return window.matchMedia('(prefers-color-scheme: dark)').matches;
}

export function useTheme() {
  const [themePreference, setThemePreferenceState] =
    useState<ThemePreference>(getInitialPreference);
  const [ecoGlass, setEcoGlassState] = useState<boolean>(getInitialEcoGlass);
  const [systemPrefersDark, setSystemPrefersDark] = useState<boolean>(getSystemPrefersDark);

  useEffect(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return;
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const handleChange = (e: MediaQueryListEvent) => {
      setSystemPrefersDark(e.matches);
    };
    setSystemPrefersDark(mq.matches);
    if (typeof mq.addEventListener === 'function') {
      mq.addEventListener('change', handleChange);
      return () => mq.removeEventListener('change', handleChange);
    }
    mq.addListener(handleChange);
    return () => mq.removeListener(handleChange);
  }, []);

  const resolvedTheme: AppTheme =
    themePreference === 'system' ? (systemPrefersDark ? 'dark' : 'light') : themePreference;
  const isDark = resolvedTheme === 'dark';

  useEffect(() => {
    document.documentElement.classList.toggle('dark', isDark);
    document.documentElement.style.backgroundColor = isDark ? '#141A26' : '#DCE4F3';

    const metaTheme = document.querySelector('meta[name="theme-color"]');
    if (metaTheme) {
      metaTheme.setAttribute('content', isDark ? '#141A26' : '#DCE4F3');
    }

    try {
      localStorage.setItem(STORAGE_KEY, themePreference);
    } catch {
      // Ignore storage errors
    }
  }, [isDark, themePreference]);

  useEffect(() => {
    document.documentElement.classList.toggle('eco-glass', ecoGlass);
    try {
      localStorage.setItem(ECO_GLASS_STORAGE_KEY, ecoGlass ? '1' : '0');
    } catch {
      // Ignore storage errors
    }
  }, [ecoGlass]);

  const setTheme = useCallback((next: ThemePreference) => {
    setThemePreferenceState(next);
  }, []);

  const toggleTheme = useCallback(() => {
    setThemePreferenceState((prev) =>
      prev === 'system' ? 'light' : prev === 'light' ? 'dark' : 'system'
    );
  }, []);

  const setEcoGlass = useCallback((next: boolean) => {
    setEcoGlassState(next);
  }, []);

  const toggleEcoGlass = useCallback(() => {
    setEcoGlassState((prev) => !prev);
  }, []);

  return {
    theme: resolvedTheme,
    themePreference,
    isDark,
    ecoGlass,
    setTheme,
    toggleTheme,
    setEcoGlass,
    toggleEcoGlass,
  };
}
