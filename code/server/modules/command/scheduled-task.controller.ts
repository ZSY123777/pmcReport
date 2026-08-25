import { Controller, Get, Param } from '@nestjs/common';
import type {
  ScheduledTaskListResponse,
  ScheduledTaskRecentRecordsResponse,
} from '@shared/api.interface';
import { CommandService } from './command.service';

@Controller('api/scheduled-tasks')
export class ScheduledTaskController {
  constructor(private readonly commandService: CommandService) {}

  @Get()
  async listScheduledTasks(): Promise<ScheduledTaskListResponse> {
    return this.commandService.listScheduledTasks();
  }

  @Get(':commandCode/recent-records')
  async getRecentRecords(
    @Param('commandCode') commandCode: string,
  ): Promise<ScheduledTaskRecentRecordsResponse> {
    return this.commandService.getRecentRecords(commandCode);
  }
}
