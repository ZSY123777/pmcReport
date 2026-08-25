import {
  BadGatewayException,
  BadRequestException,
  Inject,
  Injectable,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import { Readable } from 'node:stream';
import {
  HttpForwarderService,
  type ForwardResponseDto,
} from '@lark-apaas/nestjs-http-forwarder';
import {
  DRIZZLE_DATABASE,
  type PostgresJsDatabase,
} from '@lark-apaas/fullstack-nestjs-core';
import { asc, desc, eq } from 'drizzle-orm';
import {
  commandConfig,
  executionRecord,
  executionStep,
} from '@server/database/schema';
import { EXTERNAL_EXECUTION_API } from './external-api.config';
import type {
  ExecutionStatus,
  ExecutionStatusResponse,
  ExecutionStepItem,
  ExecutionStepsResponse,
  ExecutionStepType,
  TriggerExecutionRequest,
  TriggerExecutionResponse,
} from '@shared/api.interface';

type CommandConfigRow = typeof commandConfig.$inferSelect;
type ExecutionRecordRow = typeof executionRecord.$inferSelect;
type ExecutionRecordInsert = typeof executionRecord.$inferInsert;
type ExecutionRecordPatch = Partial<ExecutionRecordInsert>;
type ExecutionStepRow = typeof executionStep.$inferSelect;
type ExecutionStepInsert = typeof executionStep.$inferInsert;

const NOT_CONFIGURED_MESSAGE: string =
  '外部执行接口未配置，请提供服务端执行模块配置外部接口地址后再触发执行';

const EXTERNAL_STATUS_MAP: Record<string, ExecutionStatus> = {
  pending: 'queued',
  queued: 'queued',
  processing: 'running',
  running: 'running',
  succeeded: 'success',
  success: 'success',
  fail: 'failed',
  failed: 'failed',
  error: 'failed',
};

interface ExternalTriggerResponseData {
  executionId?: unknown;
  execution_id?: unknown;
  id?: unknown;
  taskId?: unknown;
  instanceId?: unknown;
}

interface ExternalStatusResponseData {
  status?: unknown;
  progressMessage?: unknown;
  progress_message?: unknown;
  message?: unknown;
  resultFileUrl?: unknown;
  result_file_url?: unknown;
  fileUrl?: unknown;
  failureReason?: unknown;
  failure_reason?: unknown;
  error?: unknown;
  executionLog?: unknown;
  execution_log?: unknown;
  log?: unknown;
}

@Injectable()
export class ExecutionService {
  private readonly logger: Logger = new Logger(ExecutionService.name);

  constructor(
    private readonly httpForwarder: HttpForwarderService,
    @Inject(DRIZZLE_DATABASE)
    private readonly db: PostgresJsDatabase,
  ) {}

  private emptyToUndefined(value: string): string | undefined {
    return value === '' ? undefined : value;
  }

  private pickString(value: unknown): string | undefined {
    if (typeof value === 'string' && value !== '') {
      return value;
    }
    if (typeof value === 'number') {
      return String(value);
    }
    return undefined;
  }

  private mapExternalStatus(raw: unknown): ExecutionStatus {
    if (typeof raw !== 'string') {
      return 'running';
    }
    const mapped: ExecutionStatus | undefined =
      EXTERNAL_STATUS_MAP[raw.toLowerCase()];
    return mapped ?? 'running';
  }

  private extractForwardErrorReason(error: unknown): string {
    if (error && typeof error === 'object') {
      const code: unknown = (error as { code?: unknown }).code;
      if (code === 'UPSTREAM_TIMEOUT') {
        return '上游接口响应超时';
      }
      if (code === 'UPSTREAM_UNREACHABLE') {
        return '上游接口不可达，请确认内网穿透配置';
      }
      const details: unknown = (
        error as {
          response?: { data?: { error?: { details?: unknown } } };
        }
      ).response?.data?.error?.details;
      if (
        typeof details === 'string' &&
        details.includes('PROXY_TOKEN_FETCH_FAILED')
      ) {
        return '内网转发通道未配置，请先为应用配置内网穿透后再触发执行';
      }
      const message: unknown = (error as { message?: unknown }).message;
      if (typeof message === 'string' && message !== '') {
        if (
          message.includes('jwtToken') ||
          message.includes('proxy/config')
        ) {
          return '内网转发通道未配置，请先为应用配置内网穿透后再触发执行';
        }
        return message;
      }
    }
    return error instanceof Error ? error.message : String(error);
  }

  private async readStreamText(body: Readable): Promise<string> {
    const chunks: Buffer[] = [];
    for await (const chunk of body) {
      chunks.push(Buffer.from(chunk as Uint8Array));
    }
    return Buffer.concat(chunks).toString('utf-8');
  }

  private async forwardGet(
    targetUrl: string,
    scene: string,
  ): Promise<unknown> {
    let response: ForwardResponseDto;
    try {
      response = await this.httpForwarder.forward({
        method: 'GET',
        targetUrl,
      });
    } catch (error: unknown) {
      this.logger.error(
        `外部执行接口调用失败（${scene}）: ${targetUrl}`,
        this.errorStack(error),
      );
      throw new BadGatewayException(
        `外部执行接口调用失败：${this.extractForwardErrorReason(error)}`,
      );
    }
    const text: string = await this.readStreamText(response.body);
    if (response.status < 200 || response.status >= 300) {
      this.logger.error(
        `外部执行接口返回异常（${scene}）: status=${response.status}, body=${text.slice(0, 500)}`,
      );
      throw new BadGatewayException(
        `外部执行接口返回异常状态 ${response.status}`,
      );
    }
    if (text.trim() === '') {
      return {};
    }
    try {
      return JSON.parse(text) as unknown;
    } catch {
      return text.trim();
    }
  }

  private appendQueryParams(
    baseUrl: string,
    params: Record<string, string>,
  ): string {
    const entries: Array<[string, string]> = Object.entries(params).filter(
      (entry: [string, string]) => entry[1].trim() !== '',
    );
    if (entries.length === 0) {
      return baseUrl;
    }
    try {
      const url: URL = new URL(baseUrl);
      for (const [key, value] of entries) {
        url.searchParams.set(key, value);
      }
      return url.toString();
    } catch {
      return baseUrl;
    }
  }

  private errorStack(error: unknown): string {
    return error instanceof Error && error.stack
      ? error.stack
      : String(error);
  }

  private async appendStepEvent(
    executionId: string,
    stepType: ExecutionStepType,
    stepName: string,
    detail: string,
  ): Promise<void> {
    const latest: ExecutionStepRow[] = await this.db
      .select()
      .from(executionStep)
      .where(eq(executionStep.executionId, executionId))
      .orderBy(desc(executionStep.occurredAt), desc(executionStep.id))
      .limit(1);
    const last: ExecutionStepRow | undefined = latest[0];
    if (
      last &&
      last.stepType === stepType &&
      last.stepName === stepName &&
      last.detail === detail
    ) {
      return;
    }
    const values: ExecutionStepInsert = {
      executionId,
      stepType,
      stepName,
      detail,
      occurredAt: new Date(),
    };
    await this.db.insert(executionStep).values(values);
  }

  private buildStatusResponse(
    record: ExecutionRecordRow,
  ): ExecutionStatusResponse {
    return {
      executionId: record.executionId,
      status: record.status as ExecutionStatus,
      progressMessage: undefined,
      resultFileUrl: this.emptyToUndefined(record.resultFileUrl),
      failureReason: this.emptyToUndefined(record.failureReason),
      executionLog: this.emptyToUndefined(record.executionLog),
    };
  }

  async trigger(
    userId: string,
    dto: TriggerExecutionRequest,
  ): Promise<TriggerExecutionResponse> {
    const commands: CommandConfigRow[] = await this.db
      .select()
      .from(commandConfig)
      .where(eq(commandConfig.commandCode, dto.commandCode));
    const command: CommandConfigRow | undefined = commands[0];
    if (!command) {
      throw new NotFoundException(`指令不存在: ${dto.commandCode}`);
    }

    const triggerUrl: string =
      command.apiUrl.trim() !== ''
        ? command.apiUrl
        : EXTERNAL_EXECUTION_API.triggerUrl;
    if (triggerUrl === '') {
      throw new BadRequestException(
        '该指令未配置执行 API 地址，请在指令配置页补充后再触发执行',
      );
    }

    if (command.needsParams) {
      const params: Record<string, string> | undefined = dto.params;
      const hasValue: boolean =
        !!params &&
        Object.keys(params).length > 0 &&
        Object.values(params).some((value: string) => value.trim() !== '');
      if (!hasValue) {
        throw new BadRequestException('该指令需要填写查询参数后才能执行');
      }
    }

    const dispatchUrl: string = this.appendQueryParams(
      triggerUrl,
      dto.params ?? {},
    );
    const data: unknown = await this.forwardGet(dispatchUrl, '触发');
    const candidate: unknown =
      data && typeof data === 'object'
        ? ((data as ExternalTriggerResponseData).executionId ??
          (data as ExternalTriggerResponseData).execution_id ??
          (data as ExternalTriggerResponseData).id ??
          (data as ExternalTriggerResponseData).taskId ??
          (data as ExternalTriggerResponseData).instanceId)
        : undefined;
    const externalExecutionId: string =
      this.pickString(candidate) ?? `${command.commandCode}-${Date.now()}`;

    const values: ExecutionRecordInsert = {
      executionId: externalExecutionId,
      commandCode: command.commandCode,
      commandName: command.name,
      triggerType: 'manual',
      triggerUser: userId,
      status: 'queued',
      resultFileUrl: '',
      failureReason: '',
      executionLog: '',
    };
    const stepValues: ExecutionStepInsert = {
      executionId: externalExecutionId,
      stepType: 'progress',
      stepName: '已提交执行',
      detail: `指令 ${command.name} 已提交至执行接口`,
      occurredAt: new Date(),
    };
    await this.db.transaction(async (tx) => {
      await tx.insert(executionRecord).values(values);
      await tx.insert(executionStep).values(stepValues);
    });

    this.logger.log(
      `执行记录已创建: ${externalExecutionId} (指令 ${command.commandCode}, 触发人 ${userId})`,
    );
    return { executionId: externalExecutionId, status: 'queued' };
  }

  async getStatus(executionId: string): Promise<ExecutionStatusResponse> {
    const rows: ExecutionRecordRow[] = await this.db
      .select()
      .from(executionRecord)
      .where(eq(executionRecord.executionId, executionId));
    const record: ExecutionRecordRow | undefined = rows[0];
    if (!record) {
      throw new NotFoundException(`执行记录不存在: ${executionId}`);
    }

    const currentStatus: ExecutionStatus = record.status as ExecutionStatus;
    if (currentStatus === 'success' || currentStatus === 'failed') {
      return this.buildStatusResponse(record);
    }

    const commandRows: CommandConfigRow[] = await this.db
      .select()
      .from(commandConfig)
      .where(eq(commandConfig.commandCode, record.commandCode));
    const command: CommandConfigRow | undefined = commandRows[0];
    const statusUrl: string =
      command !== undefined && command.statusApiUrl !== ''
        ? command.statusApiUrl
        : command?.apiUrl ?? EXTERNAL_EXECUTION_API.statusUrl;
    if (statusUrl === '') {
      throw new BadRequestException(NOT_CONFIGURED_MESSAGE);
    }

    const rawData: unknown = await this.forwardGet(statusUrl, '状态查询');
    const externalData: ExternalStatusResponseData =
      rawData && typeof rawData === 'object'
        ? (rawData as ExternalStatusResponseData)
        : { status: rawData };

    const status: ExecutionStatus = this.mapExternalStatus(externalData.status);
    const progressMessage: string | undefined = this.pickString(
      externalData.progressMessage ??
        externalData.progress_message ??
        externalData.message,
    );
    const resultFileUrl: string | undefined = this.pickString(
      externalData.resultFileUrl ??
        externalData.result_file_url ??
        externalData.fileUrl,
    );
    const failureReason: string | undefined = this.pickString(
      externalData.failureReason ??
        externalData.failure_reason ??
        externalData.error,
    );
    const executionLog: string | undefined = this.pickString(
      externalData.executionLog ??
        externalData.execution_log ??
        externalData.log,
    );

    const isTerminal: boolean = status === 'success' || status === 'failed';
    const now: Date = new Date();
    const patch: ExecutionRecordPatch = { status, updatedAt: now };
    if (executionLog !== undefined) {
      patch.executionLog = executionLog;
    }
    if (isTerminal) {
      patch.finishedAt = now;
      patch.resultFileUrl = resultFileUrl ?? '';
      patch.failureReason = failureReason ?? '';
      if (executionLog === undefined) {
        patch.executionLog = '';
      }
    }

    const updated: Array<{ id: string }> = await this.db
      .update(executionRecord)
      .set(patch)
      .where(eq(executionRecord.executionId, executionId))
      .returning({ id: executionRecord.id });
    if (updated.length === 0) {
      throw new NotFoundException(`执行记录不存在: ${executionId}`);
    }

    if (progressMessage !== undefined) {
      await this.appendStepEvent(executionId, 'progress', progressMessage, '');
    }
    if (status === 'success') {
      await this.appendStepEvent(executionId, 'success', '执行完成', '');
    } else if (status === 'failed') {
      await this.appendStepEvent(
        executionId,
        'failed',
        '执行失败',
        failureReason ?? '',
      );
    }

    this.logger.log(
      `执行状态已更新: ${executionId} -> ${status}${isTerminal ? '（终态归档）' : ''}`,
    );
    return {
      executionId: record.executionId,
      status,
      progressMessage,
      resultFileUrl,
      failureReason,
      executionLog,
    };
  }

  async getSteps(executionId: string): Promise<ExecutionStepsResponse> {
    const rows: ExecutionStepRow[] = await this.db
      .select()
      .from(executionStep)
      .where(eq(executionStep.executionId, executionId))
      .orderBy(asc(executionStep.occurredAt), asc(executionStep.id));
    const items: ExecutionStepItem[] = rows.map((row: ExecutionStepRow) => ({
      id: row.id,
      executionId: row.executionId,
      stepName: row.stepName,
      stepType: row.stepType as ExecutionStepType,
      detail: row.detail,
      occurredAt: row.occurredAt.toISOString(),
    }));
    return { items };
  }
}
