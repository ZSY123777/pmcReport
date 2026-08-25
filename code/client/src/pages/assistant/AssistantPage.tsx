import dayjs from 'dayjs';
import { Bot, CircleDot, Settings2 } from 'lucide-react';
import { Link } from 'react-router-dom';
import { CommandSelectorPanel } from './components/command-selector-panel';
import { ExecutionFeedbackPanel } from './components/execution-feedback-panel';
import { ScheduledTaskPanel } from './components/scheduled-task-panel';
import { HistoryPanel } from './components/history-panel';
import { UsageGuidePanel } from './components/usage-guide-panel';

const AssistantPage = () => {
  const today: string = dayjs().format('YYYY-MM-DD ddd');
  return (
    <div className="min-h-screen bg-background">
      <header className="border-b border-border bg-foreground">
        <div className="mx-auto flex w-full max-w-5xl flex-wrap items-center justify-between gap-3 px-4 py-5 lg:px-6">
          <div className="flex items-center gap-3">
            <div className="flex size-10 shrink-0 items-center justify-center rounded-sm bg-primary text-primary-foreground">
              <Bot className="size-5" />
            </div>
            <div>
              <h1 className="text-lg font-semibold tracking-tight text-white">
                自动化操作助手
              </h1>
              <p className="mt-0.5 text-xs text-white/60">
                项目运营团队的自动化操作工作台 ·
                指令执行 / 状态跟踪 / 历史回溯，一屏完成
              </p>
            </div>
          </div>
          <div className="flex items-center gap-2.5">
            <Link
              to="/config"
              className="flex items-center gap-1.5 rounded-sm border border-white/15 bg-white/5 px-2.5 py-1 text-xs text-white/80 transition-colors duration-200 hover:bg-white/10 hover:text-white"
            >
              <Settings2 className="size-3.5" />
              指令配置
            </Link>
            <span className="rounded-sm border border-white/15 bg-white/5 px-2.5 py-1 font-mono text-xs text-white/80">
              {today}
            </span>
            <span className="flex items-center gap-1.5 rounded-sm border border-success/40 bg-success/15 px-2.5 py-1 text-xs font-medium text-success">
              <CircleDot className="size-3" />
              系统正常
            </span>
          </div>
        </div>
      </header>
      <main className="mx-auto w-full max-w-5xl space-y-5 px-4 py-6 lg:px-6">
        <CommandSelectorPanel />
        <ExecutionFeedbackPanel />
        <ScheduledTaskPanel />
        <HistoryPanel />
        <UsageGuidePanel />
      </main>
      <footer className="pb-6 text-center text-xs text-muted-foreground">
        项目运营部 · 自动化操作工作台
      </footer>
    </div>
  );
};

export default AssistantPage;
