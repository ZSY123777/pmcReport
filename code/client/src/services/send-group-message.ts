import { capabilityClient } from '@lark-apaas/client-toolkit';
import { logger } from '@lark-apaas/client-toolkit/logger';
import type {
  AutomationResultGroupNotificationOneInput,
  AutomationResultGroupNotificationOneOutput,
} from '@shared/plugin-types';

export const GROUP_NOTIFICATION_PLUGIN_ID =
  'automation_result_group_notification_1';

export interface SendResultToGroupParams {
  chatId: string;
  instructionName: string;
  executionId: string;
  resultFileUrl: string;
}

export const sendResultToGroup = async (
  params: SendResultToGroupParams
): Promise<boolean> => {
  const input: AutomationResultGroupNotificationOneInput = {
    chat_id: params.chatId,
    instruction_name: params.instructionName,
    execution_id: params.executionId,
    result_file_url: params.resultFileUrl,
  };
  const payload: Record<string, unknown> = { ...input };
  try {
    const result: AutomationResultGroupNotificationOneOutput =
      await capabilityClient
        .load(GROUP_NOTIFICATION_PLUGIN_ID)
        .call<AutomationResultGroupNotificationOneOutput>(
          'send_feishu_message',
          payload
        );
    if (!result.success) {
      logger.error('群通知发送失败', JSON.stringify({ input }));
    }
    return result.success;
  } catch (error: unknown) {
    logger.error(
      '群通知发送异常',
      JSON.stringify({
        pluginInstanceId: GROUP_NOTIFICATION_PLUGIN_ID,
        actionKey: 'send_feishu_message',
        input,
        error: String(error),
      })
    );
    throw error;
  }
};
