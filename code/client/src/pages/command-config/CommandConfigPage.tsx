import { useCallback, useEffect, useState } from 'react';
import dayjs from 'dayjs';
import { ArrowLeft, Pencil, Plus, Settings2, Trash2 } from 'lucide-react';
import { Link } from 'react-router-dom';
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
import { CommandFormDialog } from './command-form-dialog';

const CommandConfigPage = () => {
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [items, setItems] = useState<CommandConfigItem[]>([]);
  const [formOpen, setFormOpen] = useState<boolean>(false);
  const [editing, setEditing] = useState<CommandConfigItem | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<CommandConfigItem | null>(
    null,
  );
  const [deleting, setDeleting] = useState<boolean>(false);

  const loadCommands = useCallback(async (): Promise<void> => {
    setLoading(true);
    setError(null);
    try {
      const response: CommandListResponse = await fetchCommands();
      setItems(response.items ?? []);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : '指令配置加载失败');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadCommands();
  }, [loadCommands]);

  const handleCreate = (): void => {
    setEditing(null);
    setFormOpen(true);
  };

  const handleEdit = (item: CommandConfigItem): void => {
    setEditing(item);
    setFormOpen(true);
  };

  const handleDeleteConfirm = async (): Promise<void> => {
    if (!deleteTarget) {
      return;
    }
    setDeleting(true);
    try {
      await deleteCommand(deleteTarget.commandCode);
      toast.success('指令已删除');
      setDeleteTarget(null);
      void loadCommands();
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : '删除失败，请稍后重试');
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="min-h-screen bg-background">
      <header className="border-b border-border bg-foreground">
        <div className="mx-auto flex w-full max-w-5xl items-center gap-3 px-4 py-5 lg:px-6">
          <Link
            to="/"
            className="flex size-8 shrink-0 items-center justify-center rounded-sm border border-white/15 bg-white/5 text-white/80 transition-colors duration-200 hover:bg-white/10 hover:text-white"
          >
            <ArrowLeft className="size-4" />
          </Link>
          <div className="flex size-10 shrink-0 items-center justify-center rounded-sm bg-primary text-primary-foreground">
            <Settings2 className="size-5" />
          </div>
          <div>
            <h1 className="text-lg font-semibold tracking-tight text-white">
              指令配置
            </h1>
            <p className="mt-0.5 text-xs text-white/60">
              对接执行触发方式与结果发送目标 · 保存后立即在工作台生效
            </p>
          </div>
        </div>
      </header>

      <main className="mx-auto w-full max-w-5xl space-y-5 px-4 py-6 lg:px-6">
        <div className="rounded-sm border border-primary/20 bg-primary/5 px-3 py-2.5 text-xs leading-relaxed text-muted-foreground">
          <span className="font-medium text-primary">触发方式</span>
          ：手动指令在工作台点击「立即执行」触发；定时指令按执行周期由执行系统调度。
          <span className="ml-3 font-medium text-primary">结果发送</span>
          ：为指令配置通知群后，执行成功即可将结果文件一键发送到对应飞书群。
        </div>

        <section className="rounded-sm border border-border bg-card">
          <div className="flex items-center justify-between border-b border-border p-4">
            <div>
              <h2 className="text-sm font-semibold text-foreground">指令列表</h2>
              <p className="mt-0.5 text-xs text-muted-foreground">
                共 {items.length} 条指令配置
              </p>
            </div>
            <Button size="sm" onClick={handleCreate} data-ai-section-type="button">
              <Plus className="size-4" />
              新建指令
            </Button>
          </div>
          <div className="p-4">
            {loading ? (
              <div className="space-y-2">
                <Skeleton className="h-12 w-full" />
                <Skeleton className="h-12 w-full" />
                <Skeleton className="h-12 w-full" />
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
            ) : items.length === 0 ? (
              <Empty>
                <EmptyHeader>
                  <EmptyTitle>暂无指令配置</EmptyTitle>
                  <EmptyDescription>
                    点击「新建指令」创建第一条指令，配置触发方式与结果通知群
                  </EmptyDescription>
                </EmptyHeader>
              </Empty>
            ) : (
              <div className="overflow-x-auto">
                <Table>
                  <TableHeader>
                    <TableRow className="bg-muted/40">
                      <TableHead>指令编码</TableHead>
                      <TableHead>指令名称</TableHead>
                      <TableHead>触发方式</TableHead>
                      <TableHead>执行周期</TableHead>
                      <TableHead>执行 API</TableHead>
                      <TableHead>下次执行</TableHead>
                      <TableHead>查询参数</TableHead>
                      <TableHead>结果通知群</TableHead>
                      <TableHead className="text-right">操作</TableHead>
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    {items.map((item: CommandConfigItem) => (
                      <TableRow
                        key={item.id}
                        className="h-12 transition-colors duration-200 hover:bg-accent/60"
                      >
                        <TableCell className="whitespace-nowrap font-mono text-xs">
                          {item.commandCode}
                        </TableCell>
                        <TableCell className="font-medium text-foreground">
                          {item.name}
                        </TableCell>
                        <TableCell>
                          {item.type === 'scheduled' ? (
                            <Badge
                              variant="secondary"
                              className="rounded-full bg-primary/10 px-2.5 py-0.5 font-medium text-primary hover:bg-primary/10"
                            >
                              定时任务
                            </Badge>
                          ) : (
                            <Badge
                              variant="secondary"
                              className="rounded-full bg-accent px-2.5 py-0.5 font-medium text-accent-foreground hover:bg-accent"
                            >
                              手动触发
                            </Badge>
                          )}
                        </TableCell>
                        <TableCell>
                          {item.type === 'scheduled'
                            ? item.scheduleCycle ?? '—'
                            : '—'}
                        </TableCell>
                        <TableCell className="max-w-[220px]">
                          {item.apiUrl ? (
                            <span
                              className="block truncate font-mono text-xs"
                              title={item.apiUrl}
                            >
                              {item.apiUrl}
                            </span>
                          ) : (
                            <span className="text-destructive">未配置</span>
                          )}
                        </TableCell>
                        <TableCell className="whitespace-nowrap font-mono text-xs text-muted-foreground">
                          {item.nextRunAt
                            ? dayjs(item.nextRunAt).format('YYYY-MM-DD')
                            : '—'}
                        </TableCell>
                        <TableCell>
                          {item.needsParams ? item.paramLabel ?? '需要参数' : '—'}
                        </TableCell>
                        <TableCell className="max-w-[180px]">
                          {item.notifyChatId ? (
                            <span
                              className="block truncate font-mono text-xs"
                              title={item.notifyChatId}
                            >
                              {item.notifyChatId}
                            </span>
                          ) : (
                            <span className="text-muted-foreground">未配置</span>
                          )}
                        </TableCell>
                        <TableCell className="text-right">
                          <div className="flex items-center justify-end gap-1">
                            <Button
                              variant="ghost"
                              size="sm"
                              onClick={() => handleEdit(item)}
                            >
                              <Pencil className="size-3.5" />
                              编辑
                            </Button>
                            <Button
                              variant="ghost"
                              size="sm"
                              className="text-destructive hover:bg-destructive/10 hover:text-destructive"
                              onClick={() => setDeleteTarget(item)}
                            >
                              <Trash2 className="size-3.5" />
                              删除
                            </Button>
                          </div>
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </div>
            )}
          </div>
        </section>
      </main>

      <CommandFormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        editing={editing}
        onSaved={() => void loadCommands()}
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
              」吗？历史执行记录会保留，但该指令将从工作台移除且无法再触发。
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>取消</AlertDialogCancel>
            <AlertDialogAction
              className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
              onClick={() => void handleDeleteConfirm()}
            >
              {deleting ? '删除中…' : '删除'}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  );
};

export default CommandConfigPage;
