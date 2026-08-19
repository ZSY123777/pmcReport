import ExcelJS from 'exceljs'

/** A 列起：工单号 + 图2制程汇总表头 */
const DATA_HEADERS = [
  '工单号',
  'Process',
  'Type',
  'Input',
  'OutPut',
  '1st Yield',
  'Final Yield',
  'Online',
  'IPR',
  'NG Offline',
  'Exc OutPut'
]

const SUMMARY_HEADERS = ['工单号', 'FormID', '状态', '数据行数', '错误信息', '页面URL']

/** 淡绿色表头 */
const HEADER_FILL = {
  type: 'pattern',
  pattern: 'solid',
  fgColor: { argb: 'FFC6EFCE' }
}

const HEADER_FONT = { bold: true, color: { argb: 'FF006100' } }

/** 1st Yield / Final Yield 列（1-based：F=6, G=7） */
const PCT_COLS = [6, 7]

function toNumberOrEmpty(value) {
  if (value === '' || value == null) {
    return null
  }
  const n = Number(value)
  return Number.isFinite(n) ? n : null
}

/** API 返回 91.5 表示 91.5%，写入 Excel 百分比格式需 /100 */
function toPercentValue(value) {
  const n = toNumberOrEmpty(value)
  if (n == null) {
    return null
  }
  return n / 100
}

/** 整数用 0%，其余固定两位小数，避免 0.##% 出现「100. %」 */
function percentNumFmt(percentValue) {
  if (percentValue == null || percentValue === '') {
    return '0%'
  }
  const asPercentPoints = Number(percentValue) * 100
  if (!Number.isFinite(asPercentPoints)) {
    return '0.00%'
  }
  // 允许浮点误差：100、0、38 等按整数显示
  if (Math.abs(asPercentPoints - Math.round(asPercentPoints)) < 1e-9) {
    return '0%'
  }
  return '0.00%'
}

function styleHeaderRow(row) {
  row.eachCell((cell) => {
    cell.fill = HEADER_FILL
    cell.font = HEADER_FONT
    cell.alignment = { vertical: 'middle', horizontal: 'center' }
  })
}

/** A 列：连续相同工单号纵向合并 */
function mergeOrderNoCells(worksheet, dataStartRow = 2) {
  const rowCount = worksheet.rowCount
  if (rowCount < dataStartRow) {
    return
  }

  let start = dataStartRow
  while (start <= rowCount) {
    const orderNo = worksheet.getCell(start, 1).value
    let end = start
    while (end + 1 <= rowCount && worksheet.getCell(end + 1, 1).value === orderNo) {
      end += 1
    }
    if (end > start) {
      worksheet.mergeCells(start, 1, end, 1)
      worksheet.getCell(start, 1).alignment = { vertical: 'middle', horizontal: 'center' }
    }
    start = end + 1
  }
}

export function flattenBatchResults(batchResults) {
  const all = []
  ;(batchResults || []).forEach((batch) => {
    const orderNo = batch.orderNo || ''
    ;(batch.rows || []).forEach((row) => {
      all.push({
        orderNo,
        process: row.process || '',
        type: row.type || '',
        input: row.input ?? '',
        output: row.output ?? '',
        firstYield: row.firstYield ?? '',
        finalYield: row.finalYield ?? '',
        online: row.online ?? '',
        ipr: row.ipr ?? '',
        ngOffline: row.ngOffline ?? '',
        excOutput: row.excOutput ?? ''
      })
    })
  })
  return all
}

async function writeAndDownload(workbook, filename) {
  const buffer = await workbook.xlsx.writeBuffer()
  const blob = new Blob([buffer], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
  })
  const name = filename.endsWith('.xlsx') ? filename : `${filename}.xlsx`
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.click()
  URL.revokeObjectURL(url)
}

export async function downloadWorkOrderExcel(filename, batchResults) {
  const workbook = new ExcelJS.Workbook()
  workbook.creator = 'webFetch2'

  const wsData = workbook.addWorksheet('制程汇总', {
    views: [{ state: 'frozen', ySplit: 1 }]
  })
  wsData.addRow(DATA_HEADERS)
  styleHeaderRow(wsData.getRow(1))

  const flat = flattenBatchResults(batchResults)
  flat.forEach((row) => {
    const excelRow = wsData.addRow([
      row.orderNo,
      row.process,
      row.type,
      toNumberOrEmpty(row.input) ?? row.input,
      toNumberOrEmpty(row.output) ?? row.output,
      toPercentValue(row.firstYield),
      toPercentValue(row.finalYield),
      toNumberOrEmpty(row.online) ?? row.online,
      toNumberOrEmpty(row.ipr) ?? row.ipr,
      toNumberOrEmpty(row.ngOffline) ?? row.ngOffline,
      toNumberOrEmpty(row.excOutput) ?? row.excOutput
    ])
    PCT_COLS.forEach((col) => {
      const cell = excelRow.getCell(col)
      if (cell.value != null && cell.value !== '') {
        cell.numFmt = percentNumFmt(cell.value)
      }
    })
  })

  mergeOrderNoCells(wsData)

  wsData.columns = [
    { width: 16 },
    { width: 36 },
    { width: 10 },
    { width: 10 },
    { width: 10 },
    { width: 12 },
    { width: 12 },
    { width: 10 },
    { width: 8 },
    { width: 12 },
    { width: 12 }
  ]

  const wsSummary = workbook.addWorksheet('拉取汇总', {
    views: [{ state: 'frozen', ySplit: 1 }]
  })
  wsSummary.addRow(SUMMARY_HEADERS)
  styleHeaderRow(wsSummary.getRow(1))
  ;(batchResults || []).forEach((b) => {
    wsSummary.addRow([
      b.orderNo || '',
      b.formId != null ? b.formId : '',
      b.success ? '成功' : '失败',
      (b.rows || []).length,
      b.error || '',
      b.pageUrl || ''
    ])
  })
  wsSummary.columns = [
    { width: 16 },
    { width: 12 },
    { width: 10 },
    { width: 10 },
    { width: 40 },
    { width: 48 }
  ]

  await writeAndDownload(workbook, filename)
}

export async function downloadRowsExcel(filename, pageUrl, orderNo, formId, rows) {
  await downloadWorkOrderExcel(filename, [{
    pageUrl,
    orderNo,
    formId,
    success: true,
    rows: rows || []
  }])
}
