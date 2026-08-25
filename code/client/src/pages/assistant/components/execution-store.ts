import { useSyncExternalStore } from 'react';
import { logger } from '@lark-apaas/client-toolkit/logger';
import type {
  CommandConfigItem,
  ExecutionStatus,
  ExecutionStatusResponse,
  TriggerExecutionResponse,
} from '@shared/api.interface';
import {
  fetchExecutionStatus,
  triggerExecution,
} from '@client/src/api/execution';

export type ExecutionPhase =
  | 'idle'
  | 'triggering'
  | 'polling'
  | 'terminal'
  | 'trigger-error';

export interface ExecutionSnapshot {
  phase: ExecutionPhase;
  command?: CommandConfigItem;
  params?: Record<string, string>;
  executionId?: string;
  status?: ExecutionStatus;
  progressMessage?: string;
  resultFileUrl?: string;
  failureReason?: string;
  executionLog?: string;
  triggerErrorMessage?: string;
}

const POLL_INTERVAL_MS: number = 2000;
const TERMINAL_STATUSES: ExecutionStatus[] = ['success', 'failed'];
const DEFAULT_TRIGGER_ERROR_MESSAGE: string = '触发执行失败，请稍后重试';

let snapshot: ExecutionSnapshot = { phase: 'idle' };
const listeners: Set<() => void> = new Set();
let pollTimer: ReturnType<typeof setInterval> | null = null;

const getSnapshot = (): ExecutionSnapshot => snapshot;

const subscribe = (listener: () => void): (() => void) => {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
};

const notify = (): void => {
  listeners.forEach((listener: () => void) => listener());
};

const setSnapshot = (patch: Partial<ExecutionSnapshot>): void => {
  snapshot = { ...snapshot, ...patch };
  notify();
};

const resetSnapshot = (next: ExecutionSnapshot): void => {
  snapshot = next;
  notify();
};

const clearPollTimer = (): void => {
  if (pollTimer !== null) {
    clearInterval(pollTimer);
    pollTimer = null;
  }
};

const extractTriggerErrorMessage = (error: unknown): string => {
  const data: unknown = (
    error as { response?: { data?: unknown } } | null
  )?.response?.data;
  if (typeof data === 'string' && data !== '') {
    return data;
  }
  if (data && typeof data === 'object') {
    const message: unknown = (data as { message?: unknown }).message;
    if (typeof message === 'string' && message !== '') {
      return message;
    }
    if (message && typeof message === 'object') {
      const nested: unknown = (message as { message?: unknown }).message;
      if (typeof nested === 'string' && nested !== '') {
        return nested;
      }
    }
  }
  return DEFAULT_TRIGGER_ERROR_MESSAGE;
};

const pollStatus = async (executionId: string): Promise<void> => {
  if (snapshot.phase !== 'polling' || snapshot.executionId !== executionId) {
    clearPollTimer();
    return;
  }
  try {
    const result: ExecutionStatusResponse =
      await fetchExecutionStatus(executionId);
    if (snapshot.phase !== 'polling' || snapshot.executionId !== executionId) {
      return;
    }
    const isTerminal: boolean = TERMINAL_STATUSES.includes(result.status);
    if (isTerminal) {
      clearPollTimer();
      setSnapshot({
        phase: 'terminal',
        status: result.status,
        progressMessage: result.progressMessage,
        resultFileUrl: result.resultFileUrl,
        failureReason: result.failureReason,
        executionLog: result.executionLog,
      });
      return;
    }
    setSnapshot({
      status: result.status,
      progressMessage: result.progressMessage,
      resultFileUrl: result.resultFileUrl,
      failureReason: result.failureReason,
      executionLog: result.executionLog,
    });
  } catch (error: unknown) {
    logger.error(`轮询执行状态异常: ${executionId}`, error);
  }
};

export const startExecution = async (
  command: CommandConfigItem,
  params?: Record<string, string>,
): Promise<void> => {
  clearPollTimer();
  resetSnapshot({ phase: 'triggering', command, params });
  try {
    const result: TriggerExecutionResponse = await triggerExecution({
      commandCode: command.commandCode,
      params,
    });
    clearPollTimer();
    const executionId: string = result.executionId;
    setSnapshot({
      phase: 'polling',
      executionId,
      status: result.status,
    });
    pollTimer = setInterval(() => {
      void pollStatus(executionId);
    }, POLL_INTERVAL_MS);
  } catch (error: unknown) {
    setSnapshot({
      phase: 'trigger-error',
      triggerErrorMessage: extractTriggerErrorMessage(error),
    });
  }
};

export const retryExecution = async (): Promise<void> => {
  const command: CommandConfigItem | undefined = snapshot.command;
  const params: Record<string, string> | undefined = snapshot.params;
  if (!command) {
    return;
  }
  await startExecution(command, params);
};

export const isExecuting = (snap: ExecutionSnapshot): boolean => {
  if (snap.phase === 'triggering') {
    return true;
  }
  if (snap.phase === 'polling') {
    return snap.status === undefined || !TERMINAL_STATUSES.includes(snap.status);
  }
  return false;
};

export const useExecutionSnapshot = (): ExecutionSnapshot =>
  useSyncExternalStore(subscribe, getSnapshot, getSnapshot);
