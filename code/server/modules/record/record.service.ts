import { Inject, Injectable, Logger, NotFoundException } from '@nestjs/common';
import {
  DRIZZLE_DATABASE,
  type PostgresJsDatabase,
} from '@lark-apaas/fullstack-nestjs-core';
import { and, count, desc, eq, gte, lte, type SQL } from 'drizzle-orm';
import { executionRecord } from '@server/database/schema';
import type {
  ExecutionRecordDetail,
  ExecutionRecordItem,
  ExecutionRecordListResponse,
  ExecutionRecordQuery,
  ExecutionStatus,
  TriggerType,
} from '@shared/api.interface';

type ExecutionRecordRow = typeof executionRecord.$inferSelect;

@Injectable()
export class RecordService {
  private readonly logger = new Logger(RecordService.name);

  constructor(
    @Inject(DRIZZLE_DATABASE)
    private readonly db: PostgresJsDatabase,
  ) {}

  private toTriggerType(value: string): TriggerType {
    return value === 'manual' ? 'manual' : 'scheduled';
  }

  private toStatus(value: string): ExecutionStatus {
    if (value === 'running' || value === 'success' || value === 'failed') {
      return value;
    }
    return 'queued';
  }

  private toItem(row: ExecutionRecordRow): ExecutionRecordItem {
    const item: ExecutionRecordItem = {
      id: row.id,
      executionId: row.executionId,
      commandName: row.commandName,
      triggerType: this.toTriggerType(row.triggerType),
      startedAt: row.startedAt.toISOString(),
      status: this.toStatus(row.status),
    };
    if (row.triggerUser) {
      item.triggerUserId = row.triggerUser;
    }
    if (row.finishedAt) {
      item.finishedAt = row.finishedAt.toISOString();
    }
    if (row.resultFileUrl.length > 0) {
      item.resultFileUrl = row.resultFileUrl;
    }
    if (row.failureReason.length > 0) {
      item.failureReason = row.failureReason;
    }
    return item;
  }

  async findAll(query: ExecutionRecordQuery): Promise<ExecutionRecordListResponse> {
    const page: number = Math.max(1, query.page ?? 1);
    const pageSize: number = Math.min(50, Math.max(1, query.pageSize ?? 10));

    const conditions: SQL[] = [];
    if (query.commandCode) {
      conditions.push(eq(executionRecord.commandCode, query.commandCode));
    }
    if (query.status) {
      conditions.push(eq(executionRecord.status, query.status));
    }
    if (query.startTime) {
      const start: Date = new Date(query.startTime);
      if (!Number.isNaN(start.getTime())) {
        conditions.push(gte(executionRecord.startedAt, start));
      }
    }
    if (query.endTime) {
      const end: Date = new Date(query.endTime);
      if (!Number.isNaN(end.getTime())) {
        conditions.push(lte(executionRecord.startedAt, end));
      }
    }
    const where: SQL | undefined =
      conditions.length > 0 ? and(...conditions) : undefined;

    try {
      const countResult: Array<{ count: number | string }> = await this.db
        .select({ count: count() })
        .from(executionRecord)
        .where(where);
      const total: number = Number(countResult[0]?.count ?? 0);

      const rows: ExecutionRecordRow[] = await this.db
        .select()
        .from(executionRecord)
        .where(where)
        .orderBy(desc(executionRecord.startedAt))
        .limit(pageSize)
        .offset((page - 1) * pageSize);

      return {
        items: rows.map((row: ExecutionRecordRow) => this.toItem(row)),
        total,
      };
    } catch (error) {
      const message: string =
        error instanceof Error ? error.stack ?? error.message : JSON.stringify(error);
      this.logger.error(`查询执行记录列表失败: ${message}`);
      throw error;
    }
  }

  async findById(id: string): Promise<ExecutionRecordDetail> {
    try {
      const rows: ExecutionRecordRow[] = await this.db
        .select()
        .from(executionRecord)
        .where(eq(executionRecord.id, id))
        .limit(1);

      if (rows.length === 0) {
        throw new NotFoundException(`执行记录不存在: ${id}`);
      }

      const row: ExecutionRecordRow = rows[0];
      const detail: ExecutionRecordDetail = this.toItem(row);
      if (row.executionLog.length > 0) {
        detail.executionLog = row.executionLog;
      }
      return detail;
    } catch (error) {
      if (error instanceof NotFoundException) {
        throw error;
      }
      const message: string =
        error instanceof Error ? error.stack ?? error.message : JSON.stringify(error);
      this.logger.error(`查询执行记录详情失败: ${message}`);
      throw error;
    }
  }
}
