import { useCallback, useEffect, useState } from 'react';
import type { ChangeEvent } from 'react';
import { Play, Plus, Search, Zap } from 'lucide-react';
import { toast } from 'sonner';
import type {
  CommandConfigItem,
  CommandListResponse,
} from '@shared/api.interface';
import { deleteCommand, fetchCommands } from '@client/src/api/command';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@client/src/components/ui/alert-dialog';
import { Button } from '@client/src/components/ui/button';
import {
  Empty,
  EmptyDescription,
  EmptyHeader,
  EmptyTitle,
} from '@client/src/components/ui/empty';
import { Input } from '@client/src/components/ui/input';
import { Skeleton } from '@client/src/components/ui/skeleton';
import { Spinner } from '@client/src/components/ui/spinner';
import { CommandFormDialog } from '@client/src/pages/command-config/command-form-dialog';
import { CommandCard } from './command-card';
import {
  isExecuting,
  startExecution,
  useExecutionSnapshot,
  type ExecutionSnapshot,
} from './execution-store';
import { SectionCard } from './section-card';

export const CommandSelectorPanel = () => {
  const snapshot: ExecutionSnapshot = useExecutionSnapshot();
  const executing: boolean = isExecuting(snapshot);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [commands, setCommands] = useState<CommandConfigItem[]>([]);
  const [selectedCode, setSelectedCode] = useState<string | null>(null);
  const [paramValue, setParamValue] = useState<string>('');
  const [paramError, setParamError] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState<boolean>(false);
  const [deleteTarget, setDeleteTarget] =
    useState<CommandConfigItem | null>(null);

  const loadCommands = useCallback(async (): Promise<void> => {
    setLoading(true);
    setError(null);
    try {
      const response: CommandListResponse = await fetchCommands();
      setCommands(response.items ?? []);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : '指令列表加载失败');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadCommands();
  }, [loadCommands]);

  const selectedCommand: CommandConfigItem | undefined = commands.find(
    (item: CommandConfigItem) => item.commandCode === selectedCode,
  );

  const handleSelect = (command: CommandConfigItem): void => {
    if (executing) {
      return;
    }
    setSelectedCode(command.commandCode);
    setParamValue('');
    setParamError(null);
  };

  const handleParamChange = (event: ChangeEvent<HTMLInputElement>): void => {
    setParamValue(event.target.value);
    if (paramError) {
      setParamError(null);
    }
  };

  const handleExecute = async (): Promise<void> => {
    if (!selectedCommand || executing) {
      return;
    }
    if (selectedCommand.needsParams && paramValue.trim() === '') {
      setParamError('请先填写查询参数');
      return;
    }
    setParamError(null);
    const params: Record<string, string> | undefined =
      selectedCommand.needsParams
        ? { keyword: paramValue.trim() }
        : undefined;
    await startExecution(selectedCommand, params);
  };

  const handleSaved = (): void => {
    setFormOpen(false);
    void loadCommands();
  };

  const handleDeleteConfirm = async (): Promise<void> => {
    if (!deleteTarget) {
      return;
    }
    try {
      await deleteCommand(deleteTarget.commandCode);
      toast.success('指令已删除');
      if (selectedCode === deleteTarget.commandCode) {
        setSelectedCode(null);
        setParamValue('');
        setParamError(null);
      }
      setDeleteTarget(null);
      await loadCommands();
    } catch (err: unknown) {
      toast.error(
        err instanceof Error ? err.message : '删除失败，请稍后重试',
      );
    }
  };

  return (
    <SectionCard
      icon={Zap}
      title="指令选择"
      description="选择指令并填写参数，通过立即执行或查询按钮触发"
      actions={
        <Button
          variant="outline"
          size="sm"
          onClick={() => setFormOpen(true)}
        >
          <Plus className="size-4" />
          新建指令
        </Button>
      }
    >
      <div>
        {loading ? (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <Skeleton className="h-28 w-full" />
            <Skeleton className="h-28 w-full" />
            <Skeleton className="h-28 w-full" />
            <Skeleton className="h-28 w-full" />
          </div>
        ) : error ? (
          <div className="flex flex-col items-center gap-2 py-6">
            <p className="text-sm text-destructive">{error}</p>
            <Button
              variant="outline"
              size="sm"
              onClick={() => void loadCommands()}
            >
              重试
            </Button>
          </div>
        ) : commands.length === 0 ? (
          <Empty>
            <EmptyHeader>
              <EmptyTitle>暂无可用指令</EmptyTitle>
              <EmptyDescription>当前没有配置任何指令</EmptyDescription>
            </EmptyHeader>
          </Empty>
        ) : (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
            {commands.map((command: CommandConfigItem) => (
              <CommandCard
                key={command.commandCode}
                command={command}
                isSelected={command.commandCode === selectedCode}
                executing={executing}
                onSelect={handleSelect}
                onDelete={setDeleteTarget}
              />
            ))}
          </div>
        )}
      </div>

      {selectedCommand?.needsParams && !loading && !error ? (
        <div className="mt-3 rounded-sm border border-border bg-muted/40 p-3">
          <p className="text-xs font-medium text-foreground">
            查询参数
            <span className="ml-1 font-normal text-muted-foreground">
              （{selectedCommand.paramLabel ?? '编号/名称'}）
            </span>
          </p>
          <div className="mt-2 flex gap-2">
            <Input
              value={paramValue}
              onChange={handleParamChange}
              placeholder={selectedCommand.paramLabel ?? '请输入编号/名称'}
              disabled={executing}
              className="rounded-sm bg-card"
            />
            <Button
              variant="outline"
              className="shrink-0"
              disabled={executing}
              onClick={() => void handleExecute()}
            >
              <Search className="size-4" />
              查询
            </Button>
          </div>
          {paramError ? (
            <p role="alert" className="mt-2 text-sm font-medium text-destructive">
              {paramError}
            </p>
          ) : null}
        </div>
      ) : null}

      <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-border pt-4">
        <p className="text-xs text-muted-foreground">
          {selectedCommand ? (
            <>
              当前选择：
              <span className="font-medium text-foreground">
                {selectedCommand.name}
              </span>
              <span className="mx-1.5">·</span>
              {selectedCommand.type === 'scheduled'
                ? '定时任务'
                : '手动触发'}
            </>
          ) : (
            '点击指令卡片选择要执行的对象'
          )}
        </p>
        <Button
          disabled={executing || !selectedCommand}
          onClick={() => void handleExecute()}
        >
          {executing ? <Spinner className="size-4" /> : <Play className="size-4" />}
          {executing ? '执行中' : '立即执行'}
        </Button>
      </div>

      <CommandFormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        editing={null}
        onSaved={handleSaved}
      />

      <AlertDialog
        open={deleteTarget !== null}
        onOpenChange={(open: boolean) => {
          if (!open) {
            setDeleteTarget(null);
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>删除指令</AlertDialogTitle>
            <AlertDialogDescription>
              确定删除指令「{deleteTarget?.name}
              」吗？删除后该指令将从工作台移除，历史执行记录仍会保留。
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>取消</AlertDialogCancel>
            <AlertDialogAction
              className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
              onClick={() => void handleDeleteConfirm()}
            >
              删除
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </SectionCard>
  );
};
