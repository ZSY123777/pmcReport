import { useEffect, useState, type ReactNode } from 'react';
import dayjs from 'dayjs';
import { Download } from 'lucide-react';
import { Badge } from '@client/src/components/ui/badge';
import { Button } from '@client/src/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '@client/src/components/ui/dialog';
import { Skeleton } from '@client/src/components/ui/skeleton';
import { UserDisplay } from '@client/src/components/business-ui/user-display';
import { fetchExecutionSteps } from '@client/src/api/execution';
import { fetchExecutionRecordDetail } from '@client/src/api/record';
import { cn } from '@client/src/lib/utils';
import type {
  ExecutionRecordDetail,
  ExecutionStatus,
  ExecutionStepItem,
  TriggerType,
} from '@shared/api.interface';
import { UniversalLink } from '@lark-apaas/client-toolkit/components/UniversalLink';
import { ExecutionStepTimeline } from './execution-step-timeline';

const TIME_FORMAT: string = 'YYYY-MM-DD HH:mm:ss';

const STATUS_META: Record<ExecutionStatus, { label: string; className: string }> = {
  queued: {
    label: '排队中',
    className: 'border-transparent bg-muted text-muted-foreground',
  },
  running: {
    label: '执行中',
    className: 'border-transparent bg-info/10 text-info',
  },
  success: {
    label: '成功',
    className: 'border-transparent bg-success/10 text-success',
  },
  failed: {
    label: '失败',
    className: 'border-transparent bg-destructive/10 text-destructive',
  },
};

export const StatusBadge = ({ status }: { status: ExecutionStatus }) => {
  const meta: { label: string; className: string } = STATUS_META[status];
  return (
    <Badge
      variant="secondary"
      className={cn('rounded-full font-medium', meta.className)}
    >
      {meta.label}
    </Badge>
  );
};

const TRIGGER_LABEL: Record<TriggerType, string> = {
  scheduled: '定时',
  manual: '手动',
};

export const TriggerBadge = ({ triggerType }: { triggerType: TriggerType }) => {
  return (
    <Badge variant={triggerType === 'scheduled' ? 'secondary' : 'outline'}>
      {TRIGGER_LABEL[triggerType] ?? '-'}
    </Badge>
  );
};

const InfoItem = ({ label, children }: { label: string; children: ReactNode }) => {
  return (
    <div className="space-y-1">
      <p className="text-xs text-muted-foreground">{label}</p>
      <div className="text-sm text-foreground">{children}</div>
    </div>
  );
};

interface ExecutionDetailDialogProps {
  recordId: string | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

export const ExecutionDetailDialog = ({
  recordId,
  open,
  onOpenChange,
}: ExecutionDetailDialogProps) => {
  const [detail, setDetail] = useState<ExecutionRecordDetail | null>(null);
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [steps, setSteps] = useState<ExecutionStepItem[]>([]);

  useEffect(() => {
    if (!open || !recordId) {
      return;
    }
    let cancelled: boolean = false;
    setLoading(true);
    setError(null);
    setDetail(null);
    fetchExecutionRecordDetail(recordId)
      .then((result: ExecutionRecordDetail) => {
        if (cancelled) return;
        setDetail(result);
        setLoading(false);
      })
      .catch((err: unknown) => {
        if (cancelled) return;
        setError(err instanceof Error ? err.message : '获取执行详情失败');
        setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [open, recordId]);

  useEffect(() => {
    if (!open) {
      setSteps([]);
      return;
    }
    const executionId: string | undefined = detail?.executionId;
    if (!executionId) {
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
  }, [open, detail?.executionId]);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>执行详情</DialogTitle>
          <DialogDescription className="font-mono text-xs">
            {detail?.executionId ?? recordId ?? '-'}
          </DialogDescription>
        </DialogHeader>

        {loading ? (
          <div className="space-y-3">
            <Skeleton className="h-28 w-full" />
            <Skeleton className="h-40 w-full" />
          </div>
        ) : error ? (
          <div className="rounded-sm border border-destructive/30 bg-destructive/10 p-3 text-sm text-destructive">
            {error}
          </div>
        ) : detail ? (
          <div className="space-y-4">
            <div className="grid grid-cols-2 gap-x-6 gap-y-3">
              <InfoItem label="指令名称">{detail.commandName}</InfoItem>
              <InfoItem label="触发方式">
                <TriggerBadge triggerType={detail.triggerType} />
              </InfoItem>
              <InfoItem label="触发人">
                {detail.triggerUserId ? (
                  <UserDisplay value={[detail.triggerUserId]} size="small" />
                ) : (
                  <span className="text-muted-foreground">-</span>
                )}
              </InfoItem>
              <InfoItem label="执行状态">
                <StatusBadge status={detail.status} />
              </InfoItem>
              <InfoItem label="开始时间">
                <span className="font-mono text-xs">
                  {dayjs(detail.startedAt).format(TIME_FORMAT)}
                </span>
              </InfoItem>
              <InfoItem label="结束时间">
                <span className="font-mono text-xs">
                  {detail.finishedAt
                    ? dayjs(detail.finishedAt).format(TIME_FORMAT)
                    : '-'}
                </span>
              </InfoItem>
              {detail.failureReason ? (
                <div className="col-span-2 space-y-1">
                  <p className="text-xs text-muted-foreground">失败原因</p>
                  <p className="whitespace-pre-wrap text-sm text-destructive">
                    {detail.failureReason}
                  </p>
                </div>
              ) : null}
            </div>

            <div className="space-y-1.5">
              <p className="text-xs font-medium text-foreground">执行步骤</p>
              <div className="max-h-56 overflow-auto rounded-sm border border-border bg-muted/30 p-3">
                <ExecutionStepTimeline steps={steps} />
              </div>
            </div>

            <div className="space-y-1.5">
              <p className="text-xs font-medium text-foreground">执行日志</p>
              {detail.executionLog ? (
                <pre className="max-h-64 overflow-auto whitespace-pre-wrap rounded-sm bg-muted p-3 font-mono text-xs text-foreground">
                  {detail.executionLog}
                </pre>
              ) : (
                <p className="text-sm text-muted-foreground">暂无执行日志</p>
              )}
            </div>

            {detail.resultFileUrl ? (
              <Button variant="outline" size="sm" asChild>
                <UniversalLink
                  to={detail.resultFileUrl}
                  target="_blank"
                  rel="noreferrer"
                >
                  <Download className="size-4" />
                  下载结果文件
                </UniversalLink>
              </Button>
            ) : null}
          </div>
        ) : null}
      </DialogContent>
    </Dialog>
  );
};
