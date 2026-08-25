import { Body, Controller, Delete, Get, Param, Patch, Post } from '@nestjs/common';
import { NeedLogin } from '@lark-apaas/fullstack-nestjs-core';
import type {
  CommandConfigItem,
  CommandDeleteResponse,
  CommandListResponse,
  CreateCommandRequest,
  UpdateCommandRequest,
} from '@shared/api.interface';
import { CommandService } from './command.service';

@Controller('api/commands')
export class CommandController {
  constructor(private readonly commandService: CommandService) {}

  @Get()
  async listCommands(): Promise<CommandListResponse> {
    return this.commandService.listCommands();
  }

  @NeedLogin()
  @Post()
  async createCommand(
    @Body() dto: CreateCommandRequest,
  ): Promise<CommandConfigItem> {
    return this.commandService.createCommand(dto);
  }

  @NeedLogin()
  @Patch(':commandCode')
  async updateCommand(
    @Param('commandCode') commandCode: string,
    @Body() dto: UpdateCommandRequest,
  ): Promise<CommandConfigItem> {
    return this.commandService.updateCommand(commandCode, dto);
  }

  @NeedLogin()
  @Delete(':commandCode')
  async deleteCommand(
    @Param('commandCode') commandCode: string,
  ): Promise<CommandDeleteResponse> {
    return this.commandService.deleteCommand(commandCode);
  }
}
