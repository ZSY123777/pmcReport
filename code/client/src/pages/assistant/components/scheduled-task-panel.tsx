import { useCallback, useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import dayjs from 'dayjs';
import { CalendarClock } from 'lucide-react';
import type {
  ScheduledTaskItem,
  ScheduledTaskListResponse,
} from '@shared/api.interface';
import { fetchScheduledTasks } from '@client/src/api/command';
import { Badge } from '@client/src/components/ui/badge';
import { Button } from '@client/src/components/ui/button';
import {
  Empty,
  EmptyDescription,
  EmptyHeader,
  EmptyTitle,
} from '@client/src/components/ui/empty';
import { Skeleton } from '@client/src/components/ui/skeleton';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@client/src/components/ui/table';
import { ScheduledTaskDetailDialog } from './scheduled-task-detail-dialog';
import { SectionCard } from './section-card';

const renderLastStatus = (task: ScheduledTaskItem): ReactNode => {
  if (!task.lastStatus) {
    return (
      <Badge
        variant="secondary"
        className="rounded-full bg-muted px-2.5 py-0.5 font-medium text-muted-foreground hover:bg-muted"
      >
        未执行
      </Badge>
    );
  }
  if (task.lastStatus === 'success') {
    return (
      <Badge
        variant="secondary"
        className="rounded-full bg-success/10 px-2.5 py-0.5 font-medium text-success hover:bg-success/10"
      >
        成功
      </Badge>
    );
  }
  return (
    <Badge
      variant="secondary"
      className="rounded-full bg-destructive/10 px-2.5 py-0.5 font-medium text-destructive hover:bg-destructive/10"
    >
      失败
    </Badge>
  );
};

export const ScheduledTaskPanel = () => {
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [tasks, setTasks] = useState<ScheduledTaskItem[]>([]);
  const [detailCommandCode, setDetailCommandCode] = useState<string | null>(
    null,
  );
  const [detailOpen, setDetailOpen] = useState<boolean>(false);

  const loadTasks = useCallback(async (): Promise<void> => {
    setLoading(true);
    setError(null);
    try {
      const response: ScheduledTaskListResponse = await fetchScheduledTasks();
      setTasks(response.items ?? []);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : '定时任务加载失败');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadTasks();
  }, [loadTasks]);

  const openDetail = (commandCode: string): void => {
    setDetailCommandCode(commandCode);
    setDetailOpen(true);
  };

  return (
    <SectionCard
      icon={CalendarClock}
      title="定时任务"
      description="周期任务的执行计划与最近一次结果"
    >
      <div>
        {loading ? (
          <div className="space-y-2">
            <Skeleton className="h-12 w-full" />
            <Skeleton className="h-12 w-full" />
          </div>
        ) : error ? (
          <div className="flex flex-col items-center gap-2 py-6">
            <p className="text-sm text-destructive">{error}</p>
            <Button
              variant="outline"
              size="sm"
              onClick={() => void loadTasks()}
            >
              重试
            </Button>
          </div>
        ) : tasks.length === 0 ? (
          <Empty>
            <EmptyHeader>
              <EmptyTitle>暂无定时任务</EmptyTitle>
              <EmptyDescription>当前没有配置任何定时任务</EmptyDescription>
            </EmptyHeader>
          </Empty>
        ) : (
          <Table>
            <TableHeader>
              <TableRow className="h-12 bg-muted/40">
                <TableHead>任务名称</TableHead>
                <TableHead>执行周期</TableHead>
                <TableHead>下次执行时间</TableHead>
                <TableHead>上次执行结果</TableHead>
                <TableHead className="text-right">操作</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {tasks.map((task: ScheduledTaskItem) => (
                <TableRow
                  key={task.commandCode}
                  className="h-12 transition-colors duration-200 hover:bg-accent/60"
                >
                  <TableCell className="font-medium text-foreground">
                    {task.name}
                  </TableCell>
                  <TableCell>{task.scheduleCycle}</TableCell>
                  <TableCell className="font-mono text-muted-foreground">
                    {task.nextRunAt
                      ? dayjs(task.nextRunAt).format('YYYY-MM-DD HH:mm')
                      : '—'}
                  </TableCell>
                  <TableCell>{renderLastStatus(task)}</TableCell>
                  <TableCell className="text-right">
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => openDetail(task.commandCode)}
                    >
                      查看详情
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </div>
      <ScheduledTaskDetailDialog
        commandCode={detailCommandCode}
        open={detailOpen}
        onOpenChange={setDetailOpen}
      />
    </SectionCard>
  );
};
