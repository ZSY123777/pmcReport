import { useEffect, useRef, useState } from 'react';
import dayjs from 'dayjs';
import { CalendarDays, ChevronDown, Filter, History, Inbox } from 'lucide-react';
import { Badge } from '@client/src/components/ui/badge';
import { Button } from '@client/src/components/ui/button';
import { Calendar } from '@client/src/components/ui/calendar';
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from '@client/src/components/ui/collapsible';
import { Empty, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@client/src/components/ui/empty';
import { Popover, PopoverContent, PopoverTrigger } from '@client/src/components/ui/popover';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@client/src/components/ui/select';
import { Skeleton } from '@client/src/components/ui/skeleton';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@client/src/components/ui/table';
import { UserDisplay } from '@client/src/components/business-ui/user-display';
import { fetchCommandOptions, fetchExecutionRecords, type CommandOption } from '@client/src/api/record';
import { cn } from '@client/src/lib/utils';
import type { ExecutionRecordItem, ExecutionRecordListResponse } from '@shared/api.interface';
import { ExecutionDetailDialog, StatusBadge, TriggerBadge } from './execution-detail-dialog';
import { SectionHeaderIcon } from './section-card';
import { UniversalLink } from '@lark-apaas/client-toolkit/components/UniversalLink';

const PAGE_SIZE: number = 10;
const ALL_VALUE: string = 'all';
const TIME_FORMAT: string = 'YYYY-MM-DD HH:mm:ss';

interface DateFilterProps {
  value: Date | undefined;
  onChange: (value: Date | undefined) => void;
  placeholder: string;
}

const DateFilter = ({ value, onChange, placeholder }: DateFilterProps) => {
  const [popoverOpen, setPopoverOpen] = useState<boolean>(false);
  return (
    <Popover open={popoverOpen} onOpenChange={setPopoverOpen}>
      <PopoverTrigger asChild>
        <Button
          variant="outline"
          className={cn('w-36 justify-between font-normal', !value && 'text-muted-foreground')}
        >
          {value ? dayjs(value).format('YYYY-MM-DD') : placeholder}
          <CalendarDays className="size-4 text-muted-foreground" />
        </Button>
      </PopoverTrigger>
      <PopoverContent className="w-auto p-0" align="start">
        <Calendar
          mode="single"
          selected={value}
          onSelect={(date: Date | undefined) => {
            onChange(date);
            if (date) setPopoverOpen(false);
          }}
        />
        {value ? (
          <div className="border-t border-border p-2">
            <Button variant="ghost" size="sm" className="w-full" onClick={() => onChange(undefined)}>
              清除
            </Button>
          </div>
        ) : null}
      </PopoverContent>
    </Popover>
  );
};

const RecordRow = ({ item, onViewDetail }: {
  item: ExecutionRecordItem;
  onViewDetail: (id: string) => void;
}) => {
  return (
    <TableRow className="h-12 transition-colors duration-200 hover:bg-accent/60">
      <TableCell className="font-mono text-xs">{item.executionId}</TableCell>
      <TableCell>{item.commandName}</TableCell>
      <TableCell><TriggerBadge triggerType={item.triggerType} /></TableCell>
      <TableCell>
        {item.triggerUserId ? (
          <UserDisplay value={[item.triggerUserId]} size="small" />
        ) : (
          <span className="text-muted-foreground">-</span>
        )}
      </TableCell>
      <TableCell className="whitespace-nowrap font-mono text-xs">
        {dayjs(item.startedAt).format(TIME_FORMAT)}
      </TableCell>
      <TableCell className="whitespace-nowrap font-mono text-xs">
        {item.finishedAt ? dayjs(item.finishedAt).format(TIME_FORMAT) : '-'}
      </TableCell>
      <TableCell><StatusBadge status={item.status} /></TableCell>
      <TableCell>
        {item.resultFileUrl ? (
          <UniversalLink to={item.resultFileUrl} target="_blank" rel="noreferrer" className="text-primary hover:underline">
            下载
          </UniversalLink>
        ) : (
          <span className="text-muted-foreground">-</span>
        )}
      </TableCell>
      <TableCell className="max-w-[160px]">
        {item.failureReason ? (
          <span className="block truncate text-destructive" title={item.failureReason}>
            {item.failureReason}
          </span>
        ) : (
          <span className="text-muted-foreground">-</span>
        )}
      </TableCell>
      <TableCell>
        <Button variant="ghost" size="sm" className="h-auto p-0 text-primary" onClick={() => onViewDetail(item.id)}>
          查看详情
        </Button>
      </TableCell>
    </TableRow>
  );
};

export const HistoryPanel = () => {
  const [open, setOpen] = useState<boolean>(false);
  const [commandOptions, setCommandOptions] = useState<CommandOption[]>([]);
  const [commandCode, setCommandCode] = useState<string>(ALL_VALUE);
  const [status, setStatus] = useState<string>(ALL_VALUE);
  const [startDate, setStartDate] = useState<Date | undefined>(undefined);
  const [endDate, setEndDate] = useState<Date | undefined>(undefined);
  const [page, setPage] = useState<number>(1);
  const [reloadSeq, setReloadSeq] = useState<number>(0);
  const [items, setItems] = useState<ExecutionRecordItem[]>([]);
  const [total, setTotal] = useState<number>(0);
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [detailId, setDetailId] = useState<string | null>(null);
  const [detailOpen, setDetailOpen] = useState<boolean>(false);
  const optionsLoadedRef = useRef<boolean>(false);
  const requestSeqRef = useRef<number>(0);

  // 首次展开时加载指令选项
  useEffect(() => {
    if (!open || optionsLoadedRef.current) return;
    optionsLoadedRef.current = true;
    fetchCommandOptions()
      .then((options: CommandOption[]) => setCommandOptions(options))
      .catch(() => undefined);
  }, [open]);

  // 展开及筛选条件变化时加载执行记录
  useEffect(() => {
    if (!open) return;
    const seq: number = requestSeqRef.current + 1;
    requestSeqRef.current = seq;
    setLoading(true);
    setError(null);
    fetchExecutionRecords({
      commandCode: commandCode === ALL_VALUE ? undefined : commandCode,
      status: status === ALL_VALUE ? undefined : status,
      startTime: startDate ? dayjs(startDate).startOf('day').toISOString() : undefined,
      endTime: endDate ? dayjs(endDate).endOf('day').toISOString() : undefined,
      page,
      pageSize: PAGE_SIZE,
    })
      .then((result: ExecutionRecordListResponse) => {
        if (seq !== requestSeqRef.current) return;
        setItems(result.items);
        setTotal(result.total);
        setLoading(false);
      })
      .catch((err: unknown) => {
        if (seq !== requestSeqRef.current) return;
        setError(err instanceof Error ? err.message : '获取执行记录失败');
        setLoading(false);
      });
  }, [open, commandCode, status, startDate, endDate, page, reloadSeq]);

  const handleCommandChange = (value: string): void => {
    setCommandCode(value);
    setPage(1);
  };
  const handleStatusChange = (value: string): void => {
    setStatus(value);
    setPage(1);
  };
  const handleStartDateChange = (value: Date | undefined): void => {
    setStartDate(value);
    setPage(1);
  };
  const handleEndDateChange = (value: Date | undefined): void => {
    setEndDate(value);
    setPage(1);
  };
  const totalPages: number = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const handleViewDetail = (id: string): void => {
    setDetailId(id);
    setDetailOpen(true);
  };

  return (
    <section className="rounded-sm border border-border bg-card">
      <Collapsible open={open} onOpenChange={setOpen}>
        <CollapsibleTrigger className="flex w-full items-center gap-3 p-4 text-left">
          <SectionHeaderIcon icon={History} />
          <span className="min-w-0 flex-1">
            <span className="flex items-center gap-2">
              <h2 className="text-sm font-semibold text-foreground">历史记录</h2>
              {open && !loading && total > 0 ? (
                <Badge
                  variant="secondary"
                  className="rounded-full bg-primary/10 px-2.5 py-0.5 font-mono text-xs font-medium text-primary hover:bg-primary/10"
                >
                  共 {total} 条
                </Badge>
              ) : null}
            </span>
            <span className="mt-0.5 block text-xs text-muted-foreground">
              执行记录的筛选查询与详情查看，默认收起
            </span>
          </span>
          <ChevronDown
            className={cn(
              'size-4 shrink-0 text-muted-foreground transition-transform duration-normal',
              open && 'rotate-180',
            )}
          />
        </CollapsibleTrigger>
        <CollapsibleContent>
          <div className="space-y-4 border-t border-border p-4">
            <div className="flex flex-wrap items-center gap-2 rounded-sm border border-border bg-muted/30 p-2.5">
              <Filter className="size-4 shrink-0 text-muted-foreground" />
              <Select value={commandCode} onValueChange={handleCommandChange}>
                <SelectTrigger className="w-44">
                  <SelectValue placeholder="指令名称" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={ALL_VALUE}>全部指令</SelectItem>
                  {commandOptions.map((option: CommandOption) => (
                    <SelectItem key={option.commandCode} value={option.commandCode}>
                      {option.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              <Select value={status} onValueChange={handleStatusChange}>
                <SelectTrigger className="w-32">
                  <SelectValue placeholder="执行状态" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={ALL_VALUE}>全部状态</SelectItem>
                  <SelectItem value="queued">排队中</SelectItem>
                  <SelectItem value="running">执行中</SelectItem>
                  <SelectItem value="success">成功</SelectItem>
                  <SelectItem value="failed">失败</SelectItem>
                </SelectContent>
              </Select>
              <DateFilter value={startDate} onChange={handleStartDateChange} placeholder="开始日期" />
              <DateFilter value={endDate} onChange={handleEndDateChange} placeholder="结束日期" />
            </div>

            {loading ? (
              <div className="space-y-2">
                {[0, 1, 2, 3, 4].map((index: number) => (
                  <Skeleton key={index} className="h-12 w-full" />
                ))}
              </div>
            ) : error ? (
              <div className="flex items-center justify-between rounded-sm border border-destructive/30 bg-destructive/10 p-3">
                <p className="text-sm text-destructive">{error}</p>
                <Button variant="destructive" size="sm" onClick={() => setReloadSeq(reloadSeq + 1)}>
                  重试
                </Button>
              </div>
            ) : items.length === 0 ? (
              <Empty>
                <EmptyHeader>
                  <EmptyMedia variant="icon">
                    <Inbox className="size-6" />
                  </EmptyMedia>
                  <EmptyTitle>暂无执行记录</EmptyTitle>
                  <EmptyDescription>当前筛选条件下未找到匹配的执行记录</EmptyDescription>
                </EmptyHeader>
              </Empty>
            ) : (
              <Table>
                <TableHeader>
                  <TableRow className="bg-muted/40">
                    <TableHead>执行ID</TableHead>
                    <TableHead>指令名称</TableHead>
                    <TableHead>触发方式</TableHead>
                    <TableHead>触发人</TableHead>
                    <TableHead>开始时间</TableHead>
                    <TableHead>结束时间</TableHead>
                    <TableHead>执行状态</TableHead>
                    <TableHead>结果文件</TableHead>
                    <TableHead>失败原因</TableHead>
                    <TableHead>操作</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {items.map((item: ExecutionRecordItem) => (
                    <RecordRow key={item.id} item={item} onViewDetail={handleViewDetail} />
                  ))}
                </TableBody>
              </Table>
            )}

            {!loading && !error && items.length > 0 ? (
              <div className="flex items-center justify-between">
                <p className="text-sm text-muted-foreground">共 {total} 条记录</p>
                <div className="flex items-center gap-2">
                  <Button variant="outline" size="sm" disabled={page <= 1} onClick={() => setPage(page - 1)}>
                    上一页
                  </Button>
                  <span className="text-sm text-muted-foreground">第 {page} / {totalPages} 页</span>
                  <Button variant="outline" size="sm" disabled={page >= totalPages} onClick={() => setPage(page + 1)}>
                    下一页
                  </Button>
                </div>
              </div>
            ) : null}
          </div>
        </CollapsibleContent>
      </Collapsible>
      <ExecutionDetailDialog recordId={detailId} open={detailOpen} onOpenChange={setDetailOpen} />
    </section>
  );
};
