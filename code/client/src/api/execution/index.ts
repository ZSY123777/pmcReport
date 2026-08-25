import { logger } from '@lark-apaas/client-toolkit/logger';
import { axiosForBackend } from '@lark-apaas/client-toolkit/utils/getAxiosForBackend';
import type {
  ExecutionStatusResponse,
  ExecutionStepsResponse,
  TriggerExecutionRequest,
  TriggerExecutionResponse,
} from '@shared/api.interface';

export async function triggerExecution(
  request: TriggerExecutionRequest,
): Promise<TriggerExecutionResponse> {
  try {
    const response = await axiosForBackend.post<TriggerExecutionResponse>(
      '/api/executions',
      request,
    );
    return response.data;
  } catch (error: unknown) {
    logger.error('触发执行失败', error);
    throw error;
  }
}

export async function fetchExecutionStatus(
  executionId: string,
): Promise<ExecutionStatusResponse> {
  try {
    const response = await axiosForBackend.get<ExecutionStatusResponse>(
      `/api/executions/${executionId}/status`,
    );
    return response.data;
  } catch (error: unknown) {
    logger.error(`查询执行状态失败: ${executionId}`, error);
    throw error;
  }
}

export async function fetchExecutionSteps(
  executionId: string,
): Promise<ExecutionStepsResponse> {
  try {
    const response = await axiosForBackend.get<ExecutionStepsResponse>(
      `/api/executions/${executionId}/steps`,
    );
    return response.data;
  } catch (error: unknown) {
    logger.error(`查询执行步骤失败: ${executionId}`, error);
    throw error;
  }
}
