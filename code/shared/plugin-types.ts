// ---- plugin:automation_result_group_notification_1 ----
// ============================================================
// 插件 automation_result_group_notification_1 (自动化执行结果群通知) 的类型定义
// 由 get_plugin_ai_json 自动生成
// ============================================================

export interface AutomationResultGroupNotificationOneInput {
  /** 执行ID */
  execution_id: string;
  /** 结果文件下载链接 */
  result_file_url: string;
  /** 接收通知的飞书群ID */
  chat_id: string;
  /** 执行的指令名称 */
  instruction_name: string;
}

/**
 * capabilityClient.load('automation_result_group_notification_1').call<AutomationResultGroupNotificationOneOutput>('send_feishu_message', input)
 * 直接返回此类型，无 .data 包装，直接解构使用：
 * const { success } = result;
 * 返回值形如：
 *   {"success":false}
 */
export interface AutomationResultGroupNotificationOneOutput {
  /** [object Object] */
  success: boolean;
}
// ---- end:automation_result_group_notification_1 ----