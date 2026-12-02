import { WifiOff } from 'lucide-react';
import { useOnlineStatus } from '../hooks/useOnlineStatus.ts';

export function OfflineIndicator() {
  const isOnline = useOnlineStatus();

  if (isOnline) return null;

  return (
    <div
      role="status"
      className="border-b border-[#D97706]/30 bg-[#FEF3C7]/80 px-4 py-2 text-center text-xs text-[#92400E] backdrop-blur-xl dark:border-[#D97706]/40 dark:bg-[#D97706]/20 dark:text-[#FCD34D]"
    >
      <span className="inline-flex items-center gap-1.5">
        <WifiOff className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
        <span>当前处于离线状态 — 已保留本地收藏电台与界面缓存，恢复网络后即可继续收听直播</span>
      </span>
    </div>
  );
}
