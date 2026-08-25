import { Body, Controller, Get, Param, Post, Req } from '@nestjs/common';
import { NeedLogin } from '@lark-apaas/fullstack-nestjs-core';
import type { Request } from 'express';
import type {
  ExecutionStatusResponse,
  ExecutionStepsResponse,
  TriggerExecutionRequest,
  TriggerExecutionResponse,
} from '@shared/api.interface';
import { ExecutionService } from './execution.service';

@Controller('api/executions')
export class ExecutionController {
  constructor(private readonly executionService: ExecutionService) {}

  @NeedLogin()
  @Post()
  async triggerExecution(
    @Req() req: Request,
    @Body() dto: TriggerExecutionRequest,
  ): Promise<TriggerExecutionResponse> {
    const { userId } = req.userContext;
    return this.executionService.trigger(userId, dto);
  }

  @Get(':executionId/status')
  async getStatus(
    @Param('executionId') executionId: string,
  ): Promise<ExecutionStatusResponse> {
    return this.executionService.getStatus(executionId);
  }

  @Get(':executionId/steps')
  async getSteps(
    @Param('executionId') executionId: string,
  ): Promise<ExecutionStepsResponse> {
    return this.executionService.getSteps(executionId);
  }
}
