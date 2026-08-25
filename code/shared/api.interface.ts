/* 前后端共享的类型写在这里 */

export type CommandType = 'scheduled' | 'manual';

export type TriggerType = 'scheduled' | 'manual';

export type ExecutionStatus = 'queued' | 'running' | 'success' | 'failed';

export interface CommandConfigItem {
  id: string;
  commandCode: string;
  name: string;
  type: CommandType;
  needsParams: boolean;
  paramLabel?: string;
  apiUrl?: string;
  notifyChatId?: string;
  scheduleCycle?: string;
  nextRunAt?: string;
  description: string;
}

export interface CommandListResponse {
  items: CommandConfigItem[];
}

export interface CreateCommandRequest {
  commandCode: string;
  name: string;
  type: CommandType;
  needsParams: boolean;
  paramLabel?: string;
  apiUrl?: string;
  scheduleCycle?: string;
  nextRunAt?: string;
  notifyChatId?: string;
  description?: string;
}

export type UpdateCommandRequest = Partial<
  Omit<CreateCommandRequest, 'commandCode'>
>;

export interface CommandDeleteResponse {
  success: boolean;
}

export interface ScheduledTaskItem {
  commandCode: string;
  name: string;
  scheduleCycle: string;
  nextRunAt: string;
  lastStatus?: 'success' | 'failed';
  lastFinishedAt?: string;
}

export interface ScheduledTaskListResponse {
  items: ScheduledTaskItem[];
}

export interface ScheduledTaskRecentRecord {
  executionId: string;
  commandName: string;
  triggerType: TriggerType;
  startedAt: string;
  finishedAt?: string;
  status: ExecutionStatus;
  resultFileUrl?: string;
  failureReason?: string;
}

export interface ScheduledTaskRecentRecordsResponse {
  items: ScheduledTaskRecentRecord[];
}

export interface TriggerExecutionRequest {
  commandCode: string;
  params?: Record<string, string>;
}

export interface TriggerExecutionResponse {
  executionId: string;
  status: ExecutionStatus;
}

export type ExecutionStepType = 'progress' | 'success' | 'failed';

export interface ExecutionStepItem {
  id: string;
  executionId: string;
  stepName: string;
  stepType: ExecutionStepType;
  detail: string;
  occurredAt: string;
}

export interface ExecutionStepsResponse {
  items: ExecutionStepItem[];
}

export interface ExecutionStatusResponse {
  executionId: string;
  status: ExecutionStatus;
  progressMessage?: string;
  resultFileUrl?: string;
  failureReason?: string;
  executionLog?: string;
}

export interface ExecutionRecordItem {
  id: string;
  executionId: string;
  commandName: string;
  triggerType: TriggerType;
  triggerUserId?: string;
  startedAt: string;
  finishedAt?: string;
  status: ExecutionStatus;
  resultFileUrl?: string;
  failureReason?: string;
}

export interface ExecutionRecordListResponse {
  items: ExecutionRecordItem[];
  total: number;
}

export interface ExecutionRecordDetail extends ExecutionRecordItem {
  executionLog?: string;
}

export interface ExecutionRecordQuery {
  commandCode?: string;
  status?: ExecutionStatus;
  startTime?: string;
  endTime?: string;
  page?: number;
  pageSize?: number;
}
