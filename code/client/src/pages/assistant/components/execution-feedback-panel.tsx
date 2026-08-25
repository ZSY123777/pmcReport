import { Fragment, useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import {
  Activity,
  Check,
  CheckCircle2,
  Clock3,
  Download,
  Loader2,
  RotateCw,
  Send,
  X,
  XCircle,
} from 'lucide-react';
import { UniversalLink } from '@lark-apaas/client-toolkit/components/UniversalLink';
import type { ExecutionStepItem } from '@shared/api.interface';
import { fetchExecutionSteps } from '@client/src/api/execution';
import { Button } from '@client/src/components/ui/button';
import { Spinner } from '@client/src/components/ui/spinner';
import { cn } from '@client/src/lib/utils';
import { sendResultToGroup } from '@client/src/services/send-group-message';
import {
  retryExecution,
  useExecutionSnapshot,
  type ExecutionSnapshot,
} from './execution-store';
import { ExecutionStepTimeline } from './execution-step-timeline';
import { SectionCard } from './section-card';

type StepKey = 'queued' | 'running' | 'result';
type NodeState = 'done' | 'current' | 'failed' | 'pending';
type GroupNotifyState = 'idle' | 'sending' | 'sent' | 'error';

const STEPS: Array<{ key: StepKey; label: string }> = [
  { key: 'queued', label: '排队中' },
  { key: 'running', label: '执行中' },
  { key: 'result', label: '结果' },
];

const NODE_CLASS: Record<NodeState, string> = {
  done: 'border-success bg-success/10 text-success',
  current: 'border-primary bg-primary text-primary-foreground',
  failed: 'border-destructive bg-destructive text-destructive-foreground',
  pending: 'border-border bg-card text-muted-foreground',
};

const nodeContent = (
  state: NodeState,
  key: StepKey,
  index: number,
): ReactNode => {
  if (state === 'done') {
    return <Check className="size-4" />;
  }
  if (state === 'failed') {
    return <X className="size-4" />;
  }
  if (state === 'current' && key === 'queued') {
    return <Clock3 className="size-4" />;
  }
  if (state === 'current' && key === 'running') {
    return <Loader2 className="size-4 animate-spin" />;
  }
  return <span className="font-mono text-xs">{index + 1}</span>;
};

export const ExecutionFeedbackPanel = () => {
  const snapshot: ExecutionSnapshot = useExecutionSnapshot();
  const [groupState, setGroupState] = useState<GroupNotifyState>('idle');
  const [steps, setSteps] = useState<ExecutionStepItem[]>([]);

  useEffect(() => {
    setGroupState('idle');
    setSteps([]);
  }, [snapshot.executionId]);

  useEffect(() => {
    const executionId: string | undefined = snapshot.executionId;
    if (
      !executionId ||
      (snapshot.phase !== 'polling' && snapshot.phase !== 'terminal')
    ) {
      return;
    }
    let cancelled: boolean = false;
    fetchExecutionSteps(executionId)
      .then((result) => {
        if (!cancelled) {
          setSteps(result.items);
        }
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [
    snapshot.executionId,
    snapshot.phase,
    snapshot.status,
    snapshot.progressMessage,
  ]);

  const handleSendToGroup = async (): Promise<void> => {
    const chatId: string | undefined = snapshot.command?.notifyChatId;
    if (!chatId || !snapshot.executionId || groupState === 'sending') {
      return;
    }
    setGroupState('sending');
    try {
      const ok: boolean = await sendResultToGroup({
        chatId,
        instructionName: snapshot.command?.name ?? '',
        executionId: snapshot.executionId,
        resultFileUrl: snapshot.resultFileUrl ?? '',
      });
      setGroupState(ok ? 'sent' : 'error');
    } catch {
      setGroupState('error');
    }
  };

  const isSuccess: boolean =
    snapshot.phase === 'terminal' && snapshot.status === 'success';
  const isFailed: boolean =
    snapshot.phase === 'terminal' && snapshot.status === 'failed';
  const isTriggerError: boolean = snapshot.phase === 'trigger-error';
  const isRunningState: boolean = snapshot.status === 'running';
  const inProgress: boolean =
    snapshot.phase === 'triggering' ||
    (snapshot.phase === 'polling' && !isSuccess && !isFailed);

  const queuedNode: NodeState =
    isSuccess || isFailed || isRunningState
      ? 'done'
      : snapshot.phase === 'triggering' ||
          snapshot.status === 'queued' ||
          isTriggerError
        ? 'current'
        : 'pending';
  const runningNode: NodeState =
    isSuccess || isFailed ? 'done' : isRunningState ? 'current' : 'pending';
  const resultNode: NodeState = isSuccess
    ? 'done'
    : isFailed
      ? 'failed'
      : 'pending';

  const stateFor = (key: StepKey): NodeState =>
    key === 'queued' ? queuedNode : key === 'running' ? runningNode : resultNode;

  let statusText: string | null = null;
  if (snapshot.phase === 'triggering') {
    statusText = '正在提交执行请求…';
  } else if (snapshot.status === 'queued') {
    statusText = '排队中，等待执行';
  } else if (isRunningState) {
    statusText = snapshot.progressMessage ?? '正在执行…';
  } else if (isSuccess) {
    statusText = '执行成功';
  } else if (isFailed) {
    statusText = snapshot.failureReason ?? '执行失败';
  } else if (isTriggerError) {
    statusText = snapshot.triggerErrorMessage ?? '触发执行失败，请稍后重试';
  }

  const stripClass: string =
    isFailed || isTriggerError
      ? 'border-destructive/30 bg-destructive/5'
      : isSuccess
        ? 'border-success/30 bg-success/5'
        : 'border-border bg-muted/40';

  const statusTextClass: string =
    isFailed || isTriggerError
      ? 'text-destructive'
      : isSuccess
        ? 'text-success'
        : 'text-foreground';

  const stripIcon: ReactNode = inProgress ? (
    <Spinner className="size-4 shrink-0 text-primary" />
  ) : isSuccess ? (
    <CheckCircle2 className="size-4 shrink-0 text-success" />
  ) : isFailed || isTriggerError ? (
    <XCircle className="size-4 shrink-0 text-destructive" />
  ) : null;

  return (
    <SectionCard
      icon={Activity}
      title="执行反馈"
      description="实时跟踪执行进度与结果"
    >
      {snapshot.phase === 'idle' ? (
        <div className="flex flex-col items-center gap-2 rounded-sm border border-dashed border-border bg-muted/30 px-4 py-10 text-center">
          <Activity className="size-6 text-muted-foreground" />
          <p className="text-sm text-muted-foreground">
            选择指令并点击立即执行后，这里将展示执行进度
          </p>
        </div>
      ) : (
        <div>
          <div className="flex items-start px-2">
            {STEPS.map(
              (step: { key: StepKey; label: string }, index: number) => {
                const state: NodeState = stateFor(step.key);
                const prevState: NodeState | null =
                  index === 0 ? null : stateFor(STEPS[index - 1].key);
                return (
                  <Fragment key={step.key}>
                    {index > 0 ? (
                      <div
                        className={cn(
                          'mt-[17px] h-0.5 flex-1 rounded-full transition-colors duration-200',
                          prevState === 'done' ? 'bg-success/50' : 'bg-border',
                        )}
                      />
                    ) : null}
                    <div className="flex w-20 shrink-0 flex-col items-center gap-1.5">
                      <div
                        className={cn(
                          'relative flex size-9 items-center justify-center rounded-full border-2 transition-colors duration-200',
                          NODE_CLASS[state],
                        )}
                      >
                        {state === 'current' ? (
                          <span className="absolute -inset-1.5 animate-pulse rounded-full border border-primary/30" />
                        ) : null}
                        {nodeContent(state, step.key, index)}
                      </div>
                      <span
                        className={cn(
                          'text-xs transition-colors duration-200',
                          state === 'current'
                            ? 'font-medium text-foreground'
                            : 'text-muted-foreground',
                        )}
                      >
                        {step.label}
                      </span>
                    </div>
                  </Fragment>
                );
              },
            )}
          </div>

          {statusText ? (
            <div
              className={cn(
                'mt-5 flex flex-wrap items-center justify-between gap-2 rounded-sm border px-3 py-2.5',
                stripClass,
              )}
            >
              <div className="flex min-w-0 items-center gap-2">
                {stripIcon}
                <p className={cn('text-sm font-medium', statusTextClass)}>
                  {statusText}
                </p>
              </div>
              {snapshot.executionId ? (
                <span className="shrink-0 font-mono text-xs text-muted-foreground">
                  执行编号 {snapshot.executionId}
                </span>
              ) : null}
            </div>
          ) : null}

          {steps.length > 0 ? (
            <div className="mt-4 rounded-sm border border-border bg-muted/30 p-3">
              <p className="text-xs font-medium text-foreground">
                执行步骤记录
              </p>
              <div className="mt-2.5 max-h-56 overflow-auto pr-1">
                <ExecutionStepTimeline steps={steps} />
              </div>
            </div>
          ) : null}

          {isSuccess ? (
            <div className="mt-4 flex flex-wrap items-center gap-2">
              {snapshot.resultFileUrl ? (
                <Button variant="outline" size="sm" asChild>
                  <UniversalLink
                    to={snapshot.resultFileUrl}
                    target="_blank"
                    rel="noreferrer"
                  >
                    <Download className="size-4" />
                    下载文件
                  </UniversalLink>
                </Button>
              ) : null}
              {snapshot.command?.notifyChatId ? (
                <Button
                  variant="outline"
                  size="sm"
                  disabled={groupState === 'sending' || groupState === 'sent'}
                  onClick={() => void handleSendToGroup()}
                >
                  {groupState === 'sending' ? (
                    <Spinner className="size-4" />
                  ) : groupState === 'sent' ? (
                    <Check className="size-4 text-success" />
                  ) : (
                    <Send className="size-4" />
                  )}
                  {groupState === 'sending'
                    ? '发送中'
                    : groupState === 'sent'
                      ? '已发送'
                      : '发送到群'}
                </Button>
              ) : null}
            </div>
          ) : null}

          {groupState === 'error' ? (
            <p className="mt-2 text-xs text-destructive">
              群通知发送失败，请手动转发结果文件
            </p>
          ) : null}

          {isFailed || isTriggerError ? (
            <Button
              variant="outline"
              size="sm"
              className="mt-4 border-destructive/40 text-destructive hover:bg-destructive/10 hover:text-destructive"
              onClick={() => void retryExecution()}
            >
              <RotateCw className="size-4" />
              重试
            </Button>
          ) : null}
        </div>
      )}
    </SectionCard>
  );
};
