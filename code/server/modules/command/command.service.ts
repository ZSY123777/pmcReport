import {
  BadRequestException,
  ConflictException,
  Inject,
  Injectable,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import {
  DRIZZLE_DATABASE,
  type PostgresJsDatabase,
} from '@lark-apaas/fullstack-nestjs-core';
import { and, desc, eq, inArray } from 'drizzle-orm';
import { commandConfig, executionRecord } from '@server/database/schema';
import type {
  CommandConfigItem,
  CommandDeleteResponse,
  CommandListResponse,
  CommandType,
  CreateCommandRequest,
  ExecutionStatus,
  ScheduledTaskItem,
  ScheduledTaskListResponse,
  ScheduledTaskRecentRecord,
  ScheduledTaskRecentRecordsResponse,
  TriggerType,
  UpdateCommandRequest,
} from '@shared/api.interface';

type CommandConfigRow = typeof commandConfig.$inferSelect;
type ExecutionRecordRow = typeof executionRecord.$inferSelect;

const TERMINAL_STATUSES: string[] = ['success', 'failed'];

function extractPostgresErrorCode(error: unknown): string | undefined {
  let current: unknown = error;
  for (
    let depth: number = 0;
    depth < 4 && current && typeof current === 'object';
    depth += 1
  ) {
    const { code, cause } = current as { code?: unknown; cause?: unknown };
    if (typeof code === 'string') return code;
    current = cause;
  }
  return undefined;
}

@Injectable()
export class CommandService {
  private readonly logger: Logger = new Logger(CommandService.name);

  constructor(
    @Inject(DRIZZLE_DATABASE)
    private readonly db: PostgresJsDatabase,
  ) {}

  private emptyToUndefined(value: string): string | undefined {
    return value === '' ? undefined : value;
  }

  private toItem(row: CommandConfigRow): CommandConfigItem {
    return {
      id: row.id,
      commandCode: row.commandCode,
      name: row.name,
      type: row.type as CommandType,
      needsParams: row.needsParams,
      paramLabel: this.emptyToUndefined(row.paramLabel),
      apiUrl: this.emptyToUndefined(row.apiUrl),
      notifyChatId: this.emptyToUndefined(row.notifyChatId),
      scheduleCycle: this.emptyToUndefined(row.scheduleCycle),
      nextRunAt: row.nextRunAt ? row.nextRunAt.toISOString() : undefined,
      description: row.description,
    };
  }

  async listCommands(): Promise<CommandListResponse> {
    const rows: CommandConfigRow[] = await this.db
      .select()
      .from(commandConfig);
    const items: CommandConfigItem[] = rows.map((row: CommandConfigRow) =>
      this.toItem(row),
    );
    this.logger.log(`listCommands returned ${items.length} commands`);
    return { items };
  }

  async listScheduledTasks(): Promise<ScheduledTaskListResponse> {
    const rows: CommandConfigRow[] = await this.db
      .select()
      .from(commandConfig)
      .where(eq(commandConfig.type, 'scheduled'));

    const codes: string[] = rows.map(
      (row: CommandConfigRow) => row.commandCode,
    );
    const latestRecordByCode: Map<string, ExecutionRecordRow> = new Map();
    if (codes.length > 0) {
      const records: ExecutionRecordRow[] = await this.db
        .select()
        .from(executionRecord)
        .where(
          and(
            inArray(executionRecord.commandCode, codes),
            inArray(executionRecord.status, TERMINAL_STATUSES),
          ),
        )
        .orderBy(desc(executionRecord.startedAt));
      for (const record of records) {
        if (!latestRecordByCode.has(record.commandCode)) {
          latestRecordByCode.set(record.commandCode, record);
        }
      }
    }

    const items: ScheduledTaskItem[] = rows.map((row: CommandConfigRow) => {
      const last: ExecutionRecordRow | undefined = latestRecordByCode.get(
        row.commandCode,
      );
      const item: ScheduledTaskItem = {
        commandCode: row.commandCode,
        name: row.name,
        scheduleCycle: row.scheduleCycle,
        nextRunAt: row.nextRunAt ? row.nextRunAt.toISOString() : '',
      };
      if (last) {
        item.lastStatus = last.status as 'success' | 'failed';
        if (last.finishedAt) {
          item.lastFinishedAt = last.finishedAt.toISOString();
        }
      }
      return item;
    });

    this.logger.log(`listScheduledTasks returned ${items.length} tasks`);
    return { items };
  }

  async getRecentRecords(
    commandCode: string,
  ): Promise<ScheduledTaskRecentRecordsResponse> {
    const records: ExecutionRecordRow[] = await this.db
      .select()
      .from(executionRecord)
      .where(eq(executionRecord.commandCode, commandCode))
      .orderBy(desc(executionRecord.startedAt))
      .limit(5);
    const items: ScheduledTaskRecentRecord[] = records.map(
      (record: ExecutionRecordRow) => ({
        executionId: record.executionId,
        commandName: record.commandName,
        triggerType: record.triggerType as TriggerType,
        startedAt: record.startedAt.toISOString(),
        finishedAt: record.finishedAt
          ? record.finishedAt.toISOString()
          : undefined,
        status: record.status as ExecutionStatus,
        resultFileUrl: this.emptyToUndefined(record.resultFileUrl),
        failureReason: this.emptyToUndefined(record.failureReason),
      }),
    );
    this.logger.log(
      `getRecentRecords for ${commandCode} returned ${records.length} records`,
    );
    return { items };
  }

  private validateMergedCommand(payload: {
    name: string;
    type: string;
    scheduleCycle: string;
    needsParams: boolean;
    paramLabel: string;
    apiUrl: string;
  }): void {
    if (payload.name.trim() === '') {
      throw new BadRequestException('指令名称不能为空');
    }
    if (payload.type !== 'manual' && payload.type !== 'scheduled') {
      throw new BadRequestException('触发方式必须为手动触发或定时任务');
    }
    if (payload.type === 'scheduled' && payload.scheduleCycle.trim() === '') {
      throw new BadRequestException('定时任务必须配置执行周期');
    }
    if (payload.needsParams && payload.paramLabel.trim() === '') {
      throw new BadRequestException('需要查询参数时必须配置参数名称');
    }
    if (payload.apiUrl !== '' && !/^https?:\/\//i.test(payload.apiUrl)) {
      throw new BadRequestException(
        '执行 API 地址必须以 http:// 或 https:// 开头',
      );
    }
  }

  private parseNextRunAt(value: string): Date {
    const date: Date = new Date(value);
    if (Number.isNaN(date.getTime())) {
      throw new BadRequestException('下次执行时间格式不正确');
    }
    return date;
  }

  async createCommand(dto: CreateCommandRequest): Promise<CommandConfigItem> {
    if (
      !dto.commandCode ||
      !/^[a-zA-Z][a-zA-Z0-9_]*$/.test(dto.commandCode)
    ) {
      throw new BadRequestException(
        '指令编码必须以字母开头，仅包含字母、数字和下划线',
      );
    }
    if (dto.commandCode.length > 100) {
      throw new BadRequestException('指令编码不能超过 100 个字符');
    }
    if ((dto.apiUrl ?? '').trim() === '') {
      throw new BadRequestException('请配置执行 API 地址');
    }
    this.validateMergedCommand({
      name: dto.name ?? '',
      type: dto.type ?? '',
      scheduleCycle: dto.scheduleCycle ?? '',
      needsParams: Boolean(dto.needsParams),
      paramLabel: dto.paramLabel ?? '',
      apiUrl: (dto.apiUrl ?? '').trim(),
    });
    const existing: Array<{ id: string }> = await this.db
      .select({ id: commandConfig.id })
      .from(commandConfig)
      .where(eq(commandConfig.commandCode, dto.commandCode));
    if (existing.length > 0) {
      throw new ConflictException('指令编码已存在');
    }
    const values: typeof commandConfig.$inferInsert = {
      commandCode: dto.commandCode,
      name: dto.name.trim(),
      type: dto.type,
      needsParams: Boolean(dto.needsParams),
      paramLabel: (dto.paramLabel ?? '').trim(),
      apiUrl: (dto.apiUrl ?? '').trim(),
      statusApiUrl: '',
      scheduleCycle: (dto.scheduleCycle ?? '').trim(),
      notifyChatId: (dto.notifyChatId ?? '').trim(),
      description: (dto.description ?? '').trim(),
    };
    if (dto.nextRunAt) {
      values.nextRunAt = this.parseNextRunAt(dto.nextRunAt);
    }
    try {
      const inserted: CommandConfigRow[] = await this.db
        .insert(commandConfig)
        .values(values)
        .returning();
      this.logger.log(`createCommand created ${dto.commandCode}`);
      return this.toItem(inserted[0]);
    } catch (error: unknown) {
      if (extractPostgresErrorCode(error) === '23505') {
        throw new ConflictException('指令编码已存在');
      }
      throw error;
    }
  }

  async updateCommand(
    commandCode: string,
    dto: UpdateCommandRequest,
  ): Promise<CommandConfigItem> {
    const rows: CommandConfigRow[] = await this.db
      .select()
      .from(commandConfig)
      .where(eq(commandConfig.commandCode, commandCode));
    if (rows.length === 0) {
      throw new NotFoundException('指令不存在');
    }
    const row: CommandConfigRow = rows[0];
    const patch: Partial<typeof commandConfig.$inferInsert> = {};
    if (dto.name !== undefined) patch.name = dto.name.trim();
    if (dto.type !== undefined) patch.type = dto.type;
    if (dto.needsParams !== undefined) patch.needsParams = dto.needsParams;
    if (dto.paramLabel !== undefined) patch.paramLabel = dto.paramLabel.trim();
    if (dto.apiUrl !== undefined) patch.apiUrl = dto.apiUrl.trim();
    if (dto.scheduleCycle !== undefined) {
      patch.scheduleCycle = dto.scheduleCycle.trim();
    }
    if (dto.notifyChatId !== undefined) {
      patch.notifyChatId = dto.notifyChatId.trim();
    }
    if (dto.description !== undefined) {
      patch.description = dto.description.trim();
    }
    if (dto.nextRunAt !== undefined) {
      patch.nextRunAt =
        dto.nextRunAt === '' ? null : this.parseNextRunAt(dto.nextRunAt);
    }
    if (Object.keys(patch).length === 0) {
      throw new BadRequestException('未提供可更新字段');
    }
    this.validateMergedCommand({
      name: dto.name ?? row.name,
      type: dto.type ?? row.type,
      scheduleCycle: dto.scheduleCycle ?? row.scheduleCycle,
      needsParams: dto.needsParams ?? row.needsParams,
      paramLabel: dto.paramLabel ?? row.paramLabel,
      apiUrl: dto.apiUrl ?? row.apiUrl,
    });
    const updated: CommandConfigRow[] = await this.db
      .update(commandConfig)
      .set(patch)
      .where(eq(commandConfig.commandCode, commandCode))
      .returning();
    this.logger.log(`updateCommand updated ${commandCode}`);
    return this.toItem(updated[0]);
  }

  async deleteCommand(commandCode: string): Promise<CommandDeleteResponse> {
    const deleted: Array<{ id: string }> = await this.db
      .delete(commandConfig)
      .where(eq(commandConfig.commandCode, commandCode))
      .returning({ id: commandConfig.id });
    if (deleted.length === 0) {
      throw new NotFoundException('指令不存在');
    }
    this.logger.log(`deleteCommand deleted ${commandCode}`);
    return { success: true };
  }
}
