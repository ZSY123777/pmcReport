import { axiosForBackend } from '@lark-apaas/client-toolkit/utils/getAxiosForBackend';
import { logger } from '@lark-apaas/client-toolkit/logger';
import type {
  CommandConfigItem,
  CommandListResponse,
  ExecutionRecordDetail,
  ExecutionRecordListResponse,
} from '@shared/api.interface';

export interface ExecutionRecordQueryParams {
  commandCode?: string;
  status?: string;
  startTime?: string;
  endTime?: string;
  page?: number;
  pageSize?: number;
}

export interface CommandOption {
  commandCode: string;
  name: string;
}

export const fetchExecutionRecords = async (
  params: ExecutionRecordQueryParams,
): Promise<ExecutionRecordListResponse> => {
  try {
    const searchParams: URLSearchParams = new URLSearchParams();
    if (params.commandCode) {
      searchParams.set('commandCode', params.commandCode);
    }
    if (params.status) {
      searchParams.set('status', params.status);
    }
    if (params.startTime) {
      searchParams.set('startTime', params.startTime);
    }
    if (params.endTime) {
      searchParams.set('endTime', params.endTime);
    }
    if (params.page !== undefined) {
      searchParams.set('page', String(params.page));
    }
    if (params.pageSize !== undefined) {
      searchParams.set('pageSize', String(params.pageSize));
    }
    const queryString: string = searchParams.toString();
    const url: string =
      queryString.length > 0
        ? `/api/execution-records?${queryString}`
        : '/api/execution-records';

    const response = await axiosForBackend.get<ExecutionRecordListResponse>(url);
    return response.data;
  } catch (error) {
    logger.error('获取执行记录列表失败', error);
    throw error;
  }
};

export const fetchExecutionRecordDetail = async (
  id: string,
): Promise<ExecutionRecordDetail> => {
  try {
    const response = await axiosForBackend.get<ExecutionRecordDetail>(
      `/api/execution-records/${id}`,
    );
    return response.data;
  } catch (error) {
    logger.error('获取执行记录详情失败', error);
    throw error;
  }
};

export const fetchCommandOptions = async (): Promise<CommandOption[]> => {
  try {
    const response = await axiosForBackend.get<CommandListResponse>('/api/commands');
    return response.data.items.map(
      (item: CommandConfigItem): CommandOption => ({
        commandCode: item.commandCode,
        name: item.name,
      }),
    );
  } catch (error) {
    logger.error('获取指令选项失败', error);
    throw error;
  }
};
