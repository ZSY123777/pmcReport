import { useEffect, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { toast } from 'sonner';
import type { CommandConfigItem } from '@shared/api.interface';
import { createCommand, updateCommand } from '@client/src/api/command';
import { ChatSelect } from '@client/src/components/business-ui/chat-select';
import { Button } from '@client/src/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@client/src/components/ui/dialog';
import {
  Form,
  FormControl,
  FormDescription,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@client/src/components/ui/form';
import { Input } from '@client/src/components/ui/input';
import { RadioGroup, RadioGroupItem } from '@client/src/components/ui/radio-group';
import { Spinner } from '@client/src/components/ui/spinner';
import { Switch } from '@client/src/components/ui/switch';
import { Textarea } from '@client/src/components/ui/textarea';
import {
  buildDefaultValues,
  buildPayload,
  buildUpdatePatch,
  commandFormSchema,
  type CommandFormData,
} from './command-form-schema';
import { NextRunDatePicker } from './next-run-date-picker';

interface CommandFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  editing: CommandConfigItem | null;
  onSaved: () => void;
}

export const CommandFormDialog = ({
  open,
  onOpenChange,
  editing,
  onSaved,
}: CommandFormDialogProps) => {
  const [submitting, setSubmitting] = useState<boolean>(false);
  const form = useForm<CommandFormData>({
    resolver: zodResolver(commandFormSchema),
    defaultValues: buildDefaultValues(editing),
  });

  useEffect(() => {
    if (open) {
      form.reset(buildDefaultValues(editing));
    }
  }, [open, editing, form]);

  const commandType: CommandFormData['type'] = form.watch('type');
  const needsParams: boolean = form.watch('needsParams');

  const handleSubmit = async (data: CommandFormData): Promise<void> => {
    const payload = buildPayload(data);
    setSubmitting(true);
    try {
      if (editing) {
        await updateCommand(editing.commandCode, buildUpdatePatch(payload));
        toast.success('指令配置已保存');
      } else {
        await createCommand(payload);
        toast.success('指令创建成功');
      }
      onOpenChange(false);
      onSaved();
    } catch (error: unknown) {
      toast.error(error instanceof Error ? error.message : '保存失败，请稍后重试');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle>{editing ? '编辑指令配置' : '新建指令'}</DialogTitle>
          <DialogDescription>
            配置指令的触发方式与结果发送目标，保存后立即在工作台生效
          </DialogDescription>
        </DialogHeader>
        <Form {...form}>
          <form
            onSubmit={form.handleSubmit((data) => void handleSubmit(data))}
            className="space-y-4"
          >
            <div className="flex flex-wrap gap-4">
              <FormField
                control={form.control}
                name="name"
                render={({ field }) => (
                  <FormItem className="min-w-40 flex-1">
                    <FormLabel>
                      指令名称 <span className="text-destructive">*</span>
                    </FormLabel>
                    <FormControl>
                      <Input placeholder="如：周四工单全量下载" {...field} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
              <FormField
                control={form.control}
                name="commandCode"
                render={({ field }) => (
                  <FormItem className="min-w-40 flex-1">
                    <FormLabel>
                      指令编码 <span className="text-destructive">*</span>
                    </FormLabel>
                    <FormControl>
                      <Input
                        placeholder="如：work_order_download"
                        className="font-mono"
                        disabled={editing !== null}
                        {...field}
                      />
                    </FormControl>
                    <FormDescription>
                      与执行系统对接的唯一标识，创建后不可修改
                    </FormDescription>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </div>

            <FormField
              control={form.control}
              name="type"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>
                    触发方式 <span className="text-destructive">*</span>
                  </FormLabel>
                  <FormControl>
                    <RadioGroup
                      value={field.value}
                      onValueChange={field.onChange}
                      className="flex gap-6"
                    >
                      <div className="flex items-center gap-2">
                        <RadioGroupItem value="manual" />
                        <FormLabel className="font-normal">手动触发</FormLabel>
                      </div>
                      <div className="flex items-center gap-2">
                        <RadioGroupItem value="scheduled" />
                        <FormLabel className="font-normal">定时任务</FormLabel>
                      </div>
                    </RadioGroup>
                  </FormControl>
                  {field.value === 'scheduled' ? (
                    <FormDescription>
                      定时任务由执行系统按周期自动运行，也可以随时在工作台手动触发
                    </FormDescription>
                  ) : null}
                  <FormMessage />
                </FormItem>
              )}
            />

            {commandType === 'scheduled' ? (
              <div className="flex flex-wrap gap-4">
                <FormField
                  control={form.control}
                  name="scheduleCycle"
                  render={({ field }) => (
                    <FormItem className="min-w-40 flex-1">
                      <FormLabel>
                        执行周期 <span className="text-destructive">*</span>
                      </FormLabel>
                      <FormControl>
                        <Input placeholder="如：每周四 09:00" {...field} />
                      </FormControl>
                      <FormMessage />
                    </FormItem>
                  )}
                />
                <FormField
                  control={form.control}
                  name="nextRunAt"
                  render={({ field }) => (
                    <FormItem className="min-w-40 flex-1">
                      <FormLabel>下次执行时间</FormLabel>
                      <FormControl>
                        <NextRunDatePicker
                          value={field.value}
                          onChange={field.onChange}
                        />
                      </FormControl>
                      <FormMessage />
                    </FormItem>
                  )}
                />
              </div>
            ) : null}

            <FormField
              control={form.control}
              name="apiUrl"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>
                    执行 API 地址 <span className="text-destructive">*</span>
                  </FormLabel>
                  <FormControl>
                    <Input
                      placeholder="https://your-service.example.com/run"
                      className="font-mono"
                      {...field}
                    />
                  </FormControl>
                  <FormDescription>
                    触发执行时，系统会向该地址 POST 指令编码与查询参数；执行结果文件链接回传后可发送到通知群
                  </FormDescription>
                  <FormMessage />
                </FormItem>
              )}
            />

            <FormField
              control={form.control}
              name="needsParams"
              render={({ field }) => (
                <FormItem className="flex items-center justify-between rounded-sm border border-border bg-muted/30 px-3 py-2.5">
                  <div className="space-y-1">
                    <FormLabel className="leading-none">
                      执行前需要填写查询参数
                    </FormLabel>
                    <FormDescription>
                      开启后，工作台触发该指令前需先填写参数
                    </FormDescription>
                  </div>
                  <FormControl>
                    <Switch checked={field.value} onCheckedChange={field.onChange} />
                  </FormControl>
                </FormItem>
              )}
            />

            {needsParams ? (
              <FormField
                control={form.control}
                name="paramLabel"
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>
                      参数名称 <span className="text-destructive">*</span>
                    </FormLabel>
                    <FormControl>
                      <Input placeholder="如：工单编号 / 物料名称" {...field} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
            ) : null}

            <FormField
              control={form.control}
              name="notifyChatId"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>结果通知群</FormLabel>
                  <FormControl>
                    <ChatSelect
                      value={field.value === '' ? null : field.value}
                      onChange={(value: string | null) =>
                        field.onChange(value ?? '')
                      }
                      placeholder="选择接收执行结果的飞书群"
                    />
                  </FormControl>
                  <FormDescription>
                    执行成功后，可在工作台一键将结果文件发送到该群
                  </FormDescription>
                  <FormMessage />
                </FormItem>
              )}
            />

            <FormField
              control={form.control}
              name="description"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>使用说明</FormLabel>
                  <FormControl>
                    <Textarea
                      placeholder="介绍该指令的用途、数据来源与使用注意事项"
                      rows={3}
                      {...field}
                    />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => onOpenChange(false)}
              >
                取消
              </Button>
              <Button type="submit" disabled={submitting}>
                {submitting ? <Spinner className="size-4" /> : null}
                {submitting ? '保存中' : '保存'}
              </Button>
            </DialogFooter>
          </form>
        </Form>
      </DialogContent>
    </Dialog>
  );
};
