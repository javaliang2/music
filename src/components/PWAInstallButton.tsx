import { useEffect, useState } from 'react';
import { Download, Smartphone, X } from 'lucide-react';
import { usePWAInstall } from '../hooks/usePWAInstall.ts';

interface PWAInstallButtonProps {
  compact?: boolean;
}

export function PWAInstallButton({ compact = false }: PWAInstallButtonProps) {
  const { isInstallable, isInstalled, isIOS, install } = usePWAInstall();
  const [showGuide, setShowGuide] = useState(false);

  useEffect(() => {
    if (!showGuide) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setShowGuide(false);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [showGuide]);

  if (isInstalled) {
    return null;
  }

  const handleClick = async () => {
    if (isInstallable) {
      const accepted = await install();
      if (accepted) return;
    }
    setShowGuide(true);
  };

  return (
    <>
      <button
        type="button"
        onClick={handleClick}
        className={
          compact
            ? 'flex h-10 min-h-[40px] items-center gap-1.5 rounded-xl border border-black/10 bg-white px-3 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 hover:bg-[#EFECE6] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:border-white/15 dark:bg-[#14161A] dark:text-[#F5F2EB] dark:hover:bg-[#1C1F24]'
            : 'flex h-11 items-center gap-2 rounded-lg border border-black/10 bg-white px-4 text-sm font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-colors hover:bg-[#EFECE6] focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:border-white/15 dark:bg-[#14161A] dark:text-[#F5F2EB] dark:hover:bg-[#1C1F24]'
        }
      >
        {isInstallable ? (
          <Download className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
        ) : (
          <Smartphone className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
        )}
        <span>{compact ? '安装应用' : '安装到手机桌面'}</span>
      </button>

      {showGuide && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="将星海调频安装到手机桌面"
          className="fixed inset-0 z-50 flex items-end justify-center bg-black/55 p-0 backdrop-blur-xs dark:bg-black/75 sm:items-center sm:p-4"
          onClick={() => setShowGuide(false)}
        >
          <div
            className="animate-sheet-up w-full max-w-md rounded-t-3xl border border-black/10 bg-white p-6 pb-[calc(env(safe-area-inset-bottom)+1.5rem)] text-[#18191C] shadow-2xl dark:border-white/15 dark:bg-[#121418] dark:text-[#F5F2EB] sm:rounded-2xl sm:pb-6"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mx-auto mb-4 h-1.5 w-10 rounded-full bg-black/15 dark:bg-white/20 sm:hidden" />

            <div className="flex items-start justify-between gap-4">
              <div className="flex items-center gap-3.5">
                <img
                  src="/pwa-192x192.png"
                  alt="星海调频应用图标"
                  className="h-14 w-14 rounded-2xl border border-black/10 object-cover dark:border-white/15"
                />
                <div>
                  <h2 className="font-serif-editorial text-lg font-bold text-[#18191C] dark:text-[#F5F2EB]">
                    安装「星海调频」到桌面
                  </h2>
                  <p className="mt-0.5 text-xs text-[#5A606D] dark:text-[#9CA3AF]">
                    独立图标全屏运行 · 锁屏切歌与熄屏稳定续播
                  </p>
                </div>
              </div>

              <button
                type="button"
                onClick={() => setShowGuide(false)}
                aria-label="关闭安装引导"
                className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg text-[#5A606D] hover:bg-black/5 hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:bg-white/10 dark:hover:text-[#F5F2EB]"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="mt-6 space-y-4 border-t border-black/10 pt-5 text-sm dark:border-white/10">
              {isIOS ? (
                <div className="space-y-2.5 text-[#374151] dark:text-[#D1D5DB]">
                  <p className="font-medium text-[#18191C] dark:text-[#F5F2EB]">
                    iPhone / iPad (Safari 浏览器)
                  </p>
                  <p className="text-xs leading-relaxed text-[#5A606D] dark:text-[#9CA3AF]">
                    1. 点击 Safari 底部工具栏的「分享」图标。
                    <br />
                    2. 向上滑动菜单并轻点「添加到主屏幕」。
                    <br />
                    3. 点击右上角「添加」即可在桌面直接启动。
                  </p>
                </div>
              ) : (
                <>
                  <div className="space-y-1.5">
                    <p className="text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                      安卓 Chrome / Edge 浏览器
                    </p>
                    <p className="text-xs leading-relaxed text-[#5A606D] dark:text-[#9CA3AF]">
                      1. 点击浏览器右上角菜单按钮「⋮」。
                      <br />
                      2. 选择「安装应用」或「添加到主屏幕」。
                      <br />
                      3. 确认后桌面将生成「星海调频」独立应用图标。
                    </p>
                  </div>

                  <div className="space-y-1.5 border-t border-black/10 pt-4 dark:border-white/10">
                    <p className="text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]">
                      小米 / 华为 / OPPO / 微信内打开
                    </p>
                    <p className="text-xs leading-relaxed text-[#5A606D] dark:text-[#9CA3AF]">
                      若当前在微信内打开，请先点击右上角「在默认浏览器中打开」，再通过浏览器的「添加到桌面 / 添加书签至桌面」功能安装。
                    </p>
                  </div>
                </>
              )}
            </div>

            {isInstallable && (
              <button
                type="button"
                onClick={async () => {
                  const ok = await install();
                  if (ok) setShowGuide(false);
                }}
                className="mt-6 flex h-11 w-full items-center justify-center gap-2 rounded-xl bg-[#E13B2B] text-sm font-semibold text-white hover:bg-[#C93122] dark:text-[#F5F2EB]"
              >
                <Download className="h-4 w-4" aria-hidden="true" />
                <span>立即弹出系统安装窗口</span>
              </button>
            )}

            <button
              type="button"
              onClick={() => setShowGuide(false)}
              className="mt-3 flex h-11 w-full items-center justify-center rounded-xl border border-black/10 bg-[#EFECE6] text-sm font-medium text-[#18191C] hover:bg-[#E6E2DA] dark:border-white/15 dark:bg-white/5 dark:text-[#F5F2EB] dark:hover:bg-white/10"
            >
              知道了
            </button>
          </div>
        </div>
      )}
    </>
  );
}
