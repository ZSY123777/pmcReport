import { z } from 'zod';
import type {
  CommandConfigItem,
  CreateCommandRequest,
  UpdateCommandRequest,
} from '@shared/api.interface';

export const commandFormSchema = z
  .object({
    commandCode: z
      .string()
      .min(1, '请输入指令编码')
      .max(100, '指令编码不能超过 100 个字符')
      .regex(
        /^[a-zA-Z][a-zA-Z0-9_]*$/,
        '必须以字母开头，仅包含字母、数字和下划线',
      ),
    name: z
      .string()
      .min(1, '请输入指令名称')
      .max(255, '指令名称不能超过 255 个字符'),
    type: z.enum(['manual', 'scheduled']),
    apiUrl: z
      .string()
      .min(1, '请输入执行 API 地址')
      .max(1000, 'API 地址不能超过 1000 个字符')
      .regex(/^https?:\/\//i, '必须以 http:// 或 https:// 开头'),
    needsParams: z.boolean(),
    paramLabel: z.string(),
    scheduleCycle: z.string(),
    nextRunAt: z.string(),
    notifyChatId: z.string(),
    description: z.string(),
  })
  .refine(
    (data) => data.type !== 'scheduled' || data.scheduleCycle.trim() !== '',
    { message: '定时任务必须填写执行周期', path: ['scheduleCycle'] },
  )
  .refine(
    (data) => !data.needsParams || data.paramLabel.trim() !== '',
    { message: '请填写参数名称', path: ['paramLabel'] },
  );

export type CommandFormData = z.infer<typeof commandFormSchema>;

export const buildDefaultValues = (
  editing: CommandConfigItem | null,
): CommandFormData => ({
  commandCode: editing?.commandCode ?? '',
  name: editing?.name ?? '',
  type: editing?.type ?? 'manual',
  apiUrl: editing?.apiUrl ?? '',
  needsParams: editing?.needsParams ?? false,
  paramLabel: editing?.paramLabel ?? '',
  scheduleCycle: editing?.scheduleCycle ?? '',
  nextRunAt: editing?.nextRunAt ?? '',
  notifyChatId: editing?.notifyChatId ?? '',
  description: editing?.description ?? '',
});

export const buildPayload = (data: CommandFormData): CreateCommandRequest => ({
  commandCode: data.commandCode.trim(),
  name: data.name.trim(),
  type: data.type,
  apiUrl: data.apiUrl.trim(),
  needsParams: data.needsParams,
  paramLabel: data.needsParams ? data.paramLabel.trim() : '',
  scheduleCycle: data.type === 'scheduled' ? data.scheduleCycle.trim() : '',
  nextRunAt: data.type === 'scheduled' ? data.nextRunAt : '',
  notifyChatId: data.notifyChatId.trim(),
  description: data.description.trim(),
});

export const buildUpdatePatch = (
  payload: CreateCommandRequest,
): UpdateCommandRequest => ({
  name: payload.name,
  type: payload.type,
  apiUrl: payload.apiUrl,
  needsParams: payload.needsParams,
  paramLabel: payload.paramLabel,
  scheduleCycle: payload.scheduleCycle,
  nextRunAt: payload.nextRunAt,
  notifyChatId: payload.notifyChatId,
  description: payload.description,
});
