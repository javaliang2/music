import { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import { Check, Copy, Download, PlusSquare, Share, Smartphone, X } from 'lucide-react';
import { usePWAInstall } from '../hooks/usePWAInstall.ts';

interface PWAInstallButtonProps {
  compact?: boolean;
}

export function PWAInstallButton({ compact = false }: PWAInstallButtonProps) {
  const {
    isInstallable,
    isInstalled,
    isIOS,
    iosBrowser,
    isInIframe,
    isSecure,
    install,
  } = usePWAInstall();
  const [showGuide, setShowGuide] = useState(false);
  const [copied, setCopied] = useState(false);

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

  const handleCopyUrl = async () => {
    try {
      await navigator.clipboard.writeText(window.location.href);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      // Fallback copy for restricted iOS webviews
      const input = document.createElement('input');
      input.value = window.location.href;
      document.body.appendChild(input);
      input.select();
      try {
        document.execCommand('copy');
        setCopied(true);
        window.setTimeout(() => setCopied(false), 2000);
      } catch {
        // Ignore if copy unsupported
      }
      document.body.removeChild(input);
    }
  };

  return (
    <>
      <button
        type="button"
        onClick={handleClick}
        className={
          compact
            ? 'ios-glass-control flex h-10 min-h-[40px] items-center gap-1.5 rounded-full px-3.5 text-xs font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB]'
            : 'ios-glass-control flex h-11 items-center gap-2 rounded-full px-4 text-sm font-medium text-[#18191C] whitespace-nowrap shrink-0 transition-transform active:scale-95 focus-visible:outline-2 focus-visible:outline-[#E13B2B] dark:text-[#F5F2EB]'
        }
      >
        {isInstallable ? (
          <Download className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
        ) : (
          <Smartphone className="h-4 w-4 text-[#E13B2B]" aria-hidden="true" />
        )}
        <span>{compact ? '安装应用' : '安装到手机桌面'}</span>
      </button>

      {showGuide &&
        createPortal(
          <div
            role="dialog"
            aria-modal="true"
            aria-label="将星海调频安装到手机桌面"
            className="fixed inset-0 z-50 flex items-end justify-center bg-black/45 p-0 backdrop-blur-md dark:bg-black/70 sm:items-center sm:p-4"
            onClick={() => setShowGuide(false)}
          >
            <div
              className="ios-glass-sheet animate-sheet-up max-h-[88dvh] w-full max-w-md overflow-y-auto rounded-t-[34px] border p-6 pb-[calc(env(safe-area-inset-bottom)+1.5rem)] text-[#18191C] dark:text-[#F5F2EB] sm:rounded-[30px] sm:pb-6"
              onClick={(e) => e.stopPropagation()}
            >
              <div className="mx-auto mb-4 h-1.5 w-10 rounded-full bg-black/15 dark:bg-white/25 sm:hidden" />

              <div className="flex items-start justify-between gap-4">
                <div className="flex items-center gap-3.5">
                  <img
                    src="/pwa-192x192.png"
                    alt="星海调频应用图标"
                    className="h-14 w-14 rounded-2xl border border-white/70 object-cover shadow-md dark:border-white/15"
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
                  className="ios-glass-control flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-[#5A606D] hover:text-[#18191C] dark:text-[#9CA3AF] dark:hover:text-[#F5F2EB]"
                >
                  <X className="h-5 w-5" />
                </button>
              </div>

              <div className="mt-6 space-y-4 border-t border-black/10 pt-5 text-sm dark:border-white/10">
                {isIOS ? (
                  <div className="space-y-3 text-[#374151] dark:text-[#D1D5DB]">
                    {isInIframe && (
                      <div className="rounded-2xl border border-[#D97706]/35 bg-[#FEF3C7]/75 px-3.5 py-2.5 text-xs leading-relaxed text-[#92400E] dark:bg-[#D97706]/15 dark:text-[#FCD34D]">
                        当前页面处于内嵌预览框中，iOS 无法直接在此安装桌面应用。请先复制链接并在 Safari 独立窗口中打开。
                      </div>
                    )}

                    {!isSecure && (
                      <div className="rounded-2xl border border-[#DC2626]/35 bg-[#DC2626]/10 px-3.5 py-2.5 text-xs leading-relaxed text-[#B91C1C] dark:text-[#FCA5A5]">
                        当前为非 HTTPS 链接，iOS 将限制 Service Worker 与完整 PWA 模式，建议通过 HTTPS 地址访问后添加到主屏幕。
                      </div>
                    )}

                    {iosBrowser === 'in-app' ? (
                      <>
                        <p className="font-medium text-[#18191C] dark:text-[#F5F2EB]">
                          请先切换至 Safari 浏览器
                        </p>
                        <p className="text-xs leading-relaxed text-[#5A606D] dark:text-[#9CA3AF]">
                          微信、QQ 及内置浏览器受 iOS 系统限制，不支持直接安装 PWA。
                          <br />
                          1. 点击右上角「···」菜单并选择「在 Safari 中打开」，或点击下方复制链接。
                          <br />
                          2. 在 Safari 中点击「分享」→「添加到主屏幕」即可安装。
                        </p>
                      </>
                    ) : iosBrowser === 'third-party' ? (
                      <>
                        <p className="font-medium text-[#18191C] dark:text-[#F5F2EB]">
                          iPhone / iPad (Chrome / Edge / Safari)
                        </p>
                        <p className="text-xs leading-relaxed text-[#5A606D] dark:text-[#9CA3AF]">
                          1. 点击右上角地址栏旁的
                          <Share className="mx-1 inline h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                          「分享」图标。
                          <br />
                          2. 下滑菜单选择
                          <PlusSquare className="mx-1 inline h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                          「添加到主屏幕」。
                          <br />
                          若菜单中未出现该选项，请复制下方链接并用系统自带 Safari 打开。
                        </p>
                      </>
                    ) : (
                      <>
                        <p className="font-medium text-[#18191C] dark:text-[#F5F2EB]">
                          iPhone / iPad (Safari 浏览器)
                        </p>
                        <p className="text-xs leading-relaxed text-[#5A606D] dark:text-[#9CA3AF]">
                          1. 点击工具栏中的
                          <Share className="mx-1 inline h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                          「分享」图标（新版 Safari 若隐藏在菜单中，请先点「···」再选「分享」）。
                          <br />
                          2. 向上滑动菜单（若未看到可点「更多」）并选择
                          <PlusSquare className="mx-1 inline h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                          「添加到主屏幕」。
                          <br />
                          3. 确认开启「作为 Web App 打开」后点击右上角「添加」。
                        </p>
                      </>
                    )}

                    {(isInIframe || iosBrowser !== 'safari') && (
                      <button
                        type="button"
                        onClick={handleCopyUrl}
                        className="ios-glass-control flex h-10 w-full items-center justify-center gap-2 rounded-2xl text-xs font-medium text-[#18191C] transition-transform active:scale-[0.98] dark:text-[#F5F2EB]"
                      >
                        {copied ? (
                          <>
                            <Check className="h-3.5 w-3.5 text-[#16A34A]" aria-hidden="true" />
                            <span>已复制当前网址，去 Safari 粘贴打开</span>
                          </>
                        ) : (
                          <>
                            <Copy className="h-3.5 w-3.5 text-[#E13B2B]" aria-hidden="true" />
                            <span>复制当前网址（在 Safari 中打开）</span>
                          </>
                        )}
                      </button>
                    )}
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
                  className="ios-glass-btn-primary mt-6 flex h-11 w-full items-center justify-center gap-2 rounded-2xl text-sm font-semibold text-white dark:text-[#F5F2EB]"
                >
                  <Download className="h-4 w-4" aria-hidden="true" />
                  <span>立即弹出系统安装窗口</span>
                </button>
              )}

              <button
                type="button"
                onClick={() => setShowGuide(false)}
                className="ios-glass-control mt-3 flex h-11 w-full items-center justify-center rounded-2xl text-sm font-medium text-[#18191C] dark:text-[#F5F2EB]"
              >
                知道了
              </button>
            </div>
          </div>,
          document.body
        )}
    </>
  );
}
