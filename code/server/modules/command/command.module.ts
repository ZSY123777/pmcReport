import { Module } from '@nestjs/common';
import { CommandController } from './command.controller';
import { ScheduledTaskController } from './scheduled-task.controller';
import { CommandService } from './command.service';

@Module({
  controllers: [CommandController, ScheduledTaskController],
  providers: [CommandService],
})
export class CommandModule {}
