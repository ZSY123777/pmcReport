import {
  BarChart3,
  ClipboardList,
  FileSpreadsheet,
  PackageSearch,
  Zap,
} from 'lucide-react';
import type { LucideIcon } from 'lucide-react';

const COMMAND_ICONS: Record<string, LucideIcon> = {
  thursday_work_order_full_download: ClipboardList,
  project_value_analysis_download: BarChart3,
  bom_download: FileSpreadsheet,
  material_query: PackageSearch,
};

export const getCommandIcon = (commandCode: string): LucideIcon =>
  COMMAND_ICONS[commandCode] ?? Zap;
