import { useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import dayjs from 'dayjs';
import type {
  ExecutionStatus,
  ScheduledTaskItem,
  ScheduledTaskListResponse,
  ScheduledTaskRecentRecord,
  ScheduledTaskRecentRecordsResponse,
} from '@shared/api.interface';
import {
  fetchScheduledTaskRecentRecords,
  fetchScheduledTasks,
} from '@client/src/api/command';
import { Badge } from '@client/src/components/ui/badge';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '@client/src/components/ui/dialog';
import { Skeleton } from '@client/src/components/ui/skeleton';

interface ScheduledTaskDetailDialogProps {
  commandCode: string | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

const formatTime = (value?: string): string => {
  return value ? dayjs(value).format('YYYY-MM-DD HH:mm:ss') : '—';
};

const renderStatusBadge = (status: ExecutionStatus): ReactNode => {
  if (status === 'success') {
    return (
      <Badge
        variant="secondary"
        className="rounded-full bg-success/10 px-2.5 py-0.5 font-medium text-success hover:bg-success/10"
      >
        成功
      </Badge>
    );
  }
  if (status === 'failed') {
    return (
      <Badge
        variant="secondary"
        className="rounded-full bg-destructive/10 px-2.5 py-0.5 font-medium text-destructive hover:bg-destructive/10"
      >
        失败
      </Badge>
    );
  }
  if (status === 'running') {
    return (
      <Badge
        variant="secondary"
        className="rounded-full bg-primary/10 px-2.5 py-0.5 font-medium text-primary hover:bg-primary/10"
      >
        执行中
      </Badge>
    );
  }
  return (
    <Badge
      variant="secondary"
      className="rounded-full bg-muted px-2.5 py-0.5 font-medium text-muted-foreground hover:bg-muted"
    >
      排队中
    </Badge>
  );
};

const renderLastStatus = (
  lastStatus: 'success' | 'failed' | undefined,
): ReactNode => {
  if (!lastStatus) {
    return (
      <Badge
        variant="secondary"
        className="rounded-full bg-muted px-2.5 py-0.5 font-medium text-muted-foreground hover:bg-muted"
      >
        未执行
      </Badge>
    );
  }
  return renderStatusBadge(lastStatus);
};

export const ScheduledTaskDetailDialog = ({
  commandCode,
  open,
  onOpenChange,
}: ScheduledTaskDetailDialogProps) => {
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [task, setTask] = useState<ScheduledTaskItem | null>(null);
  const [records, setRecords] = useState<ScheduledTaskRecentRecord[]>([]);

  useEffect(() => {
    if (!open || !commandCode) {
      return;
    }
    let cancelled: boolean = false;
    const loadDetail = async (): Promise<void> => {
      setLoading(true);
      setError(null);
      try {
        const [tasksResponse, recordsResponse]: [
          ScheduledTaskListResponse,
          ScheduledTaskRecentRecordsResponse,
        ] = await Promise.all([
          fetchScheduledTasks(),
          fetchScheduledTaskRecentRecords(commandCode),
        ]);
        if (cancelled) {
          return;
        }
        const matched: ScheduledTaskItem | undefined = (
          tasksResponse.items ?? []
        ).find((item: ScheduledTaskItem) => item.commandCode === commandCode);
        setTask(matched ?? null);
        setRecords(recordsResponse.items ?? []);
      } catch (err: unknown) {
        if (cancelled) {
          return;
        }
        setError(err instanceof Error ? err.message : '任务详情加载失败');
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    };
    void loadDetail();
    return () => {
      cancelled = true;
    };
  }, [open, commandCode]);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-xl rounded-sm shadow-none">
        <DialogHeader>
          <DialogTitle>{task?.name ?? '定时任务详情'}</DialogTitle>
          {task ? (
            <DialogDescription className="font-mono text-xs">
              {task.commandCode}
            </DialogDescription>
          ) : null}
        </DialogHeader>
        {loading ? (
          <div className="space-y-2">
            <Skeleton className="h-20 w-full" />
            <Skeleton className="h-28 w-full" />
          </div>
        ) : error ? (
          <p className="py-4 text-center text-sm text-destructive">{error}</p>
        ) : !task ? (
          <p className="py-4 text-center text-sm text-muted-foreground">
            未找到该定时任务
          </p>
        ) : (
          <div className="space-y-4">
            <div className="space-y-2 rounded-sm border border-border p-3 text-sm">
              <div className="flex items-center justify-between gap-2">
                <span className="text-muted-foreground">执行周期</span>
                <span className="text-foreground">{task.scheduleCycle}</span>
              </div>
              <div className="flex items-center justify-between gap-2">
                <span className="text-muted-foreground">下次执行时间</span>
                <span className="font-mono text-foreground">
                  {formatTime(task.nextRunAt || undefined)}
                </span>
              </div>
              <div className="flex items-center justify-between gap-2">
                <span className="text-muted-foreground">上次执行结果</span>
                {renderLastStatus(task.lastStatus)}
              </div>
            </div>
            <div>
              <h4 className="text-sm font-medium text-foreground">
                最近执行记录
              </h4>
              {records.length === 0 ? (
                <p className="mt-2 text-sm text-muted-foreground">
                  暂无执行记录
                </p>
              ) : (
                <ul className="mt-2 space-y-2">
                  {records.map((record: ScheduledTaskRecentRecord) => (
                    <li
                      key={record.executionId}
                      className="space-y-1 rounded-sm border border-border p-2.5"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-mono text-xs text-muted-foreground">
                          {record.executionId}
                        </span>
                        {renderStatusBadge(record.status)}
                      </div>
                      <div className="flex items-center justify-between gap-2 font-mono text-xs text-muted-foreground">
                        <span>开始 {formatTime(record.startedAt)}</span>
                        <span>结束 {formatTime(record.finishedAt)}</span>
                      </div>
                      {record.failureReason ? (
                        <p className="whitespace-pre-line break-words text-xs text-destructive">
                          失败原因：{record.failureReason}
                        </p>
                      ) : null}
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
};
