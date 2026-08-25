import { useCallback, useEffect, useState } from 'react';
import { BookOpen, ChevronDown } from 'lucide-react';
import type {
  CommandConfigItem,
  CommandListResponse,
} from '@shared/api.interface';
import { fetchCommands } from '@client/src/api/command';
import { cn } from '@client/src/lib/utils';
import { Badge } from '@client/src/components/ui/badge';
import { Button } from '@client/src/components/ui/button';
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from '@client/src/components/ui/collapsible';
import { Skeleton } from '@client/src/components/ui/skeleton';
import { getCommandIcon } from './command-icons';
import { SectionHeaderIcon } from './section-card';

export const UsageGuidePanel = () => {
  const [open, setOpen] = useState<boolean>(false);
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [commands, setCommands] = useState<CommandConfigItem[] | null>(null);

  const loadCommands = useCallback(async (): Promise<void> => {
    setLoading(true);
    setError(null);
    try {
      const response: CommandListResponse = await fetchCommands();
      setCommands(response.items ?? []);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : '使用说明加载失败');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (!open || loading || error !== null || commands !== null) {
      return;
    }
    void loadCommands();
  }, [open, loading, error, commands, loadCommands]);

  return (
    <section className="rounded-sm border border-border bg-card">
      <Collapsible open={open} onOpenChange={setOpen}>
        <CollapsibleTrigger asChild>
          <button
            type="button"
            className="flex w-full items-center gap-3 p-4 text-left"
          >
            <SectionHeaderIcon icon={BookOpen} />
            <span className="min-w-0 flex-1">
              <span className="block text-sm font-semibold text-foreground">
                使用说明
              </span>
              <span className="mt-0.5 block text-xs text-muted-foreground">
                四个指令的用途与使用步骤，点击标题展开或收起
              </span>
            </span>
            <ChevronDown
              className={cn(
                'size-4 shrink-0 text-muted-foreground transition-transform duration-200',
                open ? 'rotate-180' : '',
              )}
            />
          </button>
        </CollapsibleTrigger>
        <CollapsibleContent>
          <div className="space-y-3 border-t border-border p-4">
            {loading ? (
              <>
                <Skeleton className="h-16 w-full" />
                <Skeleton className="h-16 w-full" />
              </>
            ) : error ? (
              <div className="flex flex-col items-center gap-2 py-4">
                <p className="text-sm text-destructive">{error}</p>
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => void loadCommands()}
                >
                  重试
                </Button>
              </div>
            ) : (commands ?? []).length === 0 ? (
              <p className="text-sm text-muted-foreground">暂无使用说明</p>
            ) : (
              (commands ?? []).map((command: CommandConfigItem) => {
                const CommandIcon = getCommandIcon(command.commandCode);
                return (
                  <div
                    key={command.commandCode}
                    className="rounded-sm border border-border bg-muted/30 p-3"
                  >
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="flex size-6 shrink-0 items-center justify-center rounded-sm bg-primary/10 text-primary">
                        <CommandIcon className="size-3.5" />
                      </span>
                      <span className="text-sm font-medium text-foreground">
                        {command.name}
                      </span>
                      {command.type === 'scheduled' ? (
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
                    </div>
                    <p className="mt-2 whitespace-pre-line text-sm leading-relaxed text-muted-foreground">
                      {command.description}
                    </p>
                  </div>
                );
              })
            )}
          </div>
        </CollapsibleContent>
      </Collapsible>
    </section>
  );
};
