import dayjs from 'dayjs';
import { CheckCircle2, CircleDot, XCircle } from 'lucide-react';
import type { ExecutionStepItem } from '@shared/api.interface';
import { cn } from '@client/src/lib/utils';

const TIME_FORMAT: string = 'MM-DD HH:mm:ss';

interface ExecutionStepTimelineProps {
  steps: ExecutionStepItem[];
}

export const ExecutionStepTimeline = ({
  steps,
}: ExecutionStepTimelineProps) => {
  if (steps.length === 0) {
    return (
      <p className="text-xs text-muted-foreground">
        暂无步骤记录（历史执行未采集步骤）
      </p>
    );
  }
  return (
    <ol>
      {steps.map((step: ExecutionStepItem, index: number) => {
        const isLast: boolean = index === steps.length - 1;
        const isFailed: boolean = step.stepType === 'failed';
        const isSuccess: boolean = step.stepType === 'success';
        return (
          <li key={step.id} className="flex gap-2.5">
            <div className="flex flex-col items-center">
              {isFailed ? (
                <XCircle className="mt-0.5 size-4 shrink-0 text-destructive" />
              ) : isSuccess ? (
                <CheckCircle2 className="mt-0.5 size-4 shrink-0 text-success" />
              ) : (
                <CircleDot className="mt-0.5 size-4 shrink-0 text-primary/70" />
              )}
              {!isLast ? (
                <span className="my-0.5 w-px flex-1 bg-border" />
              ) : null}
            </div>
            <div className={cn('min-w-0 flex-1', !isLast && 'pb-3')}>
              <div className="flex flex-wrap items-baseline justify-between gap-x-3">
                <p
                  className={cn(
                    'text-sm',
                    isFailed
                      ? 'font-medium text-destructive'
                      : isSuccess
                        ? 'font-medium text-success'
                        : 'text-foreground',
                  )}
                >
                  {step.stepName}
                </p>
                <span className="shrink-0 font-mono text-xs text-muted-foreground">
                  {dayjs(step.occurredAt).format(TIME_FORMAT)}
                </span>
              </div>
              {step.detail ? (
                <p
                  className={cn(
                    'mt-0.5 whitespace-pre-wrap break-words text-xs',
                    isFailed ? 'text-destructive' : 'text-muted-foreground',
                  )}
                >
                  {step.detail}
                </p>
              ) : null}
            </div>
          </li>
        );
      })}
    </ol>
  );
};
