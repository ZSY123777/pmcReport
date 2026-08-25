import type { LucideIcon } from 'lucide-react';
import type { ReactNode } from 'react';
import { cn } from '@client/src/lib/utils';

interface SectionHeaderIconProps {
  icon: LucideIcon;
  className?: string;
}

export const SectionHeaderIcon = ({
  icon: Icon,
  className,
}: SectionHeaderIconProps) => (
  <div
    className={cn(
      'flex size-9 shrink-0 items-center justify-center rounded-sm bg-primary/10 text-primary',
      className,
    )}
  >
    <Icon className="size-4" />
  </div>
);

interface SectionCardProps {
  icon: LucideIcon;
  title: string;
  description?: string;
  actions?: ReactNode;
  children: ReactNode;
  className?: string;
  bodyClassName?: string;
}

export const SectionCard = ({
  icon,
  title,
  description,
  actions,
  children,
  className,
  bodyClassName,
}: SectionCardProps) => (
  <section className={cn('rounded-sm border border-border bg-card', className)}>
    <div className="flex items-center gap-3 border-b border-border p-4">
      <SectionHeaderIcon icon={icon} />
      <div className="min-w-0">
        <h2 className="text-sm font-semibold text-foreground">{title}</h2>
        {description ? (
          <p className="mt-0.5 truncate text-xs text-muted-foreground">
            {description}
          </p>
        ) : null}
      </div>
      {actions ? (
        <div className="ml-auto flex shrink-0 items-center gap-2">
          {actions}
        </div>
      ) : null}
    </div>
    <div className={cn('p-4', bodyClassName)}>{children}</div>
  </section>
);
