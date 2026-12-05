import { useCallback, useEffect, useState } from 'react';

interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed'; platform: string }>;
}

export type IOSBrowserKind = 'safari' | 'third-party' | 'in-app' | null;

export function usePWAInstall() {
  const [deferredPrompt, setDeferredPrompt] = useState<BeforeInstallPromptEvent | null>(null);
  const [isInstalled, setIsInstalled] = useState(false);
  const [isIOS, setIsIOS] = useState(false);
  const [isAndroid, setIsAndroid] = useState(false);
  const [iosBrowser, setIosBrowser] = useState<IOSBrowserKind>(null);
  const [isInIframe, setIsInIframe] = useState(false);
  const [isSecure, setIsSecure] = useState(true);

  useEffect(() => {
    const mediaQuery = window.matchMedia('(display-mode: standalone)');
    const checkStandalone = () => {
      const standalone =
        mediaQuery.matches ||
        (window.navigator as unknown as { standalone?: boolean }).standalone === true;
      setIsInstalled(standalone);
    };
    checkStandalone();

    const ua = window.navigator.userAgent.toLowerCase();
    const platform = (window.navigator.platform || '').toLowerCase();
    const isIPadOS =
      (/macintosh|mac os x/.test(ua) || platform === 'macintel') &&
      window.navigator.maxTouchPoints > 1;
    const detectedIOS = /iphone|ipad|ipod/.test(ua) || isIPadOS;

    setIsIOS(detectedIOS);
    setIsAndroid(/android/.test(ua));
    setIsSecure(window.isSecureContext);

    try {
      setIsInIframe(window.self !== window.top);
    } catch {
      setIsInIframe(true);
    }

    if (detectedIOS) {
      if (
        /micromessenger|qq\/|mqqbrowser|weibo|douyin|aweme|bytedance|lark|dingtalk|alipay|baiduboxapp|ucbrowser|quark/.test(
          ua
        )
      ) {
        setIosBrowser('in-app');
      } else if (/crios|edgios|fxios|opios/.test(ua)) {
        setIosBrowser('third-party');
      } else {
        setIosBrowser('safari');
      }
    } else {
      setIosBrowser(null);
    }

    const handleBeforeInstallPrompt = (e: Event) => {
      e.preventDefault();
      setDeferredPrompt(e as BeforeInstallPromptEvent);
    };

    const handleAppInstalled = () => {
      setIsInstalled(true);
      setDeferredPrompt(null);
    };

    mediaQuery.addEventListener?.('change', checkStandalone);
    window.addEventListener('beforeinstallprompt', handleBeforeInstallPrompt);
    window.addEventListener('appinstalled', handleAppInstalled);

    return () => {
      mediaQuery.removeEventListener?.('change', checkStandalone);
      window.removeEventListener('beforeinstallprompt', handleBeforeInstallPrompt);
      window.removeEventListener('appinstalled', handleAppInstalled);
    };
  }, []);

  const install = useCallback(async () => {
    if (!deferredPrompt) return false;
    await deferredPrompt.prompt();
    const { outcome } = await deferredPrompt.userChoice;
    if (outcome === 'accepted') {
      setIsInstalled(true);
      setDeferredPrompt(null);
      return true;
    }
    return false;
  }, [deferredPrompt]);

  return {
    isInstallable: Boolean(deferredPrompt),
    isInstalled,
    isIOS,
    isAndroid,
    iosBrowser,
    isInIframe,
    isSecure,
    install,
  };
}
