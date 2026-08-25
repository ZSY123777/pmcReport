import { Controller, Get, Param, Query } from '@nestjs/common';
import { RecordService } from './record.service';
import type {
  ExecutionRecordDetail,
  ExecutionRecordListResponse,
  ExecutionRecordQuery,
  ExecutionStatus,
} from '@shared/api.interface';

function isExecutionStatus(value: string): value is ExecutionStatus {
  return (
    value === 'queued' ||
    value === 'running' ||
    value === 'success' ||
    value === 'failed'
  );
}

@Controller('api/execution-records')
export class RecordController {
  constructor(private readonly recordService: RecordService) {}

  @Get()
  async listRecords(
    @Query('commandCode') commandCode?: string,
    @Query('status') status?: string,
    @Query('startTime') startTime?: string,
    @Query('endTime') endTime?: string,
    @Query('page') page?: string,
    @Query('pageSize') pageSize?: string,
  ): Promise<ExecutionRecordListResponse> {
    const parsedPage: number = Math.max(1, parseInt(page ?? '', 10) || 1);
    const parsedPageSize: number = Math.min(
      50,
      Math.max(1, parseInt(pageSize ?? '', 10) || 10),
    );

    const query: ExecutionRecordQuery = {
      page: parsedPage,
      pageSize: parsedPageSize,
    };
    if (commandCode) {
      query.commandCode = commandCode;
    }
    if (status && isExecutionStatus(status)) {
      query.status = status;
    }
    if (startTime) {
      query.startTime = startTime;
    }
    if (endTime) {
      query.endTime = endTime;
    }

    return this.recordService.findAll(query);
  }

  @Get(':id')
  async getRecord(@Param('id') id: string): Promise<ExecutionRecordDetail> {
    return this.recordService.findById(id);
  }
}
