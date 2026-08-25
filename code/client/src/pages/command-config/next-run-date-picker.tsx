import dayjs from 'dayjs';
import { CalendarDays } from 'lucide-react';
import { Button } from '@client/src/components/ui/button';
import { Calendar } from '@client/src/components/ui/calendar';
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from '@client/src/components/ui/popover';
import { cn } from '@client/src/lib/utils';

interface NextRunDatePickerProps {
  value: string;
  onChange: (value: string) => void;
}

export const NextRunDatePicker = ({
  value,
  onChange,
}: NextRunDatePickerProps) => {
  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button
          type="button"
          variant="outline"
          className={cn(
            'w-full justify-between font-normal',
            !value && 'text-muted-foreground',
          )}
        >
          {value ? dayjs(value).format('YYYY-MM-DD') : '选择日期（可选）'}
          <CalendarDays className="size-4 text-muted-foreground" />
        </Button>
      </PopoverTrigger>
      <PopoverContent className="w-auto p-0" align="start">
        <Calendar
          mode="single"
          selected={value ? new Date(value) : undefined}
          onSelect={(date: Date | undefined) =>
            onChange(date ? dayjs(date).toISOString() : '')
          }
        />
      </PopoverContent>
    </Popover>
  );
};
