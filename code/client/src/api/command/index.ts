import { logger } from '@lark-apaas/client-toolkit/logger';
import { axiosForBackend } from '@lark-apaas/client-toolkit/utils/getAxiosForBackend';
import type {
  CommandConfigItem,
  CommandDeleteResponse,
  CommandListResponse,
  CreateCommandRequest,
  ScheduledTaskListResponse,
  ScheduledTaskRecentRecordsResponse,
  UpdateCommandRequest,
} from '@shared/api.interface';

export async function fetchCommands(): Promise<CommandListResponse> {
  try {
    const response = await axiosForBackend.get<CommandListResponse>(
      '/api/commands',
    );
    return response.data;
  } catch (error: unknown) {
    logger.error('获取指令列表失败', error);
    throw error;
  }
}

export async function createCommand(
  request: CreateCommandRequest,
): Promise<CommandConfigItem> {
  try {
    const response = await axiosForBackend.post<CommandConfigItem>(
      '/api/commands',
      request,
    );
    return response.data;
  } catch (error: unknown) {
    logger.error('创建指令失败', error);
    throw error;
  }
}

export async function updateCommand(
  commandCode: string,
  request: UpdateCommandRequest,
): Promise<CommandConfigItem> {
  try {
    const response = await axiosForBackend.patch<CommandConfigItem>(
      `/api/commands/${commandCode}`,
      request,
    );
    return response.data;
  } catch (error: unknown) {
    logger.error(`更新指令失败: ${commandCode}`, error);
    throw error;
  }
}

export async function deleteCommand(
  commandCode: string,
): Promise<CommandDeleteResponse> {
  try {
    const response = await axiosForBackend.delete<CommandDeleteResponse>(
      `/api/commands/${commandCode}`,
    );
    return response.data;
  } catch (error: unknown) {
    logger.error(`删除指令失败: ${commandCode}`, error);
    throw error;
  }
}

export async function fetchScheduledTasks(): Promise<ScheduledTaskListResponse> {
  try {
    const response = await axiosForBackend.get<ScheduledTaskListResponse>(
      '/api/scheduled-tasks',
    );
    return response.data;
  } catch (error: unknown) {
    logger.error('获取定时任务列表失败', error);
    throw error;
  }
}

export async function fetchScheduledTaskRecentRecords(
  commandCode: string,
): Promise<ScheduledTaskRecentRecordsResponse> {
  try {
    const response =
      await axiosForBackend.get<ScheduledTaskRecentRecordsResponse>(
        `/api/scheduled-tasks/${commandCode}/recent-records`,
      );
    return response.data;
  } catch (error: unknown) {
    logger.error(`获取定时任务最近执行记录失败: ${commandCode}`, error);
    throw error;
  }
}
