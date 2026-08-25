import type { KeyboardEvent, MouseEvent } from 'react';
import { CheckCircle2, Trash2 } from 'lucide-react';
import type { CommandConfigItem } from '@shared/api.interface';
import { Badge } from '@client/src/components/ui/badge';
import { cn } from '@client/src/lib/utils';
import { getCommandIcon } from './command-icons';

interface CommandCardProps {
  command: CommandConfigItem;
  isSelected: boolean;
  executing: boolean;
  onSelect: (command: CommandConfigItem) => void;
  onDelete: (command: CommandConfigItem) => void;
}

export const CommandCard = ({
  command,
  isSelected,
  executing,
  onSelect,
  onDelete,
}: CommandCardProps) => {
  const CommandIcon = getCommandIcon(command.commandCode);
  return (
    <div
      role="button"
      tabIndex={0}
      aria-disabled={executing}
      onClick={() => onSelect(command)}
      onKeyDown={(event: KeyboardEvent<HTMLDivElement>) => {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault();
          onSelect(command);
        }
      }}
      className={cn(
        'group cursor-pointer rounded-sm border p-3 text-left transition-colors duration-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-2',
        isSelected
          ? 'border-primary bg-primary/5'
          : 'border-border bg-card hover:border-primary/40 hover:bg-accent',
        executing ? 'cursor-not-allowed' : '',
        executing && !isSelected ? 'opacity-60' : '',
      )}
    >
      <div className="flex items-center justify-between gap-2">
        <CommandIcon
          className={cn(
            'size-4 transition-colors duration-200',
            isSelected
              ? 'text-primary'
              : 'text-muted-foreground group-hover:text-primary',
          )}
        />
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            aria-label={`删除指令 ${command.name}`}
            disabled={executing}
            onClick={(event: MouseEvent<HTMLButtonElement>) => {
              event.stopPropagation();
              onDelete(command);
            }}
            className="rounded-sm p-0.5 text-muted-foreground opacity-0 transition-opacity duration-200 hover:text-destructive focus-visible:opacity-100 focus-visible:outline-none group-hover:opacity-100 disabled:pointer-events-none"
          >
            <Trash2 className="size-3.5" />
          </button>
          {isSelected ? (
            <CheckCircle2 className="size-4 text-primary" />
          ) : null}
          <Badge
            variant="secondary"
            className={cn(
              'shrink-0 rounded-full px-2.5 py-0.5 font-medium hover:bg-transparent',
              command.type === 'scheduled'
                ? 'bg-primary/10 text-primary hover:bg-primary/10'
                : 'bg-accent text-accent-foreground hover:bg-accent',
            )}
          >
            {command.type === 'scheduled' ? '定时任务' : '手动触发'}
          </Badge>
        </div>
      </div>
      <span className="mt-2.5 block truncate text-sm font-medium text-foreground">
        {command.name}
      </span>
      {command.description ? (
        <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">
          {command.description}
        </p>
      ) : null}
    </div>
  );
};
