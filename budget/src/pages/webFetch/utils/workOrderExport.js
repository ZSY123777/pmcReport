import * as XLSX from 'xlsx'

const DATA_HEADERS = [
  '页面URL', '工单号', 'FormID', 'Process', 'Type', 'Sub process',
  'Pit Time', 'Outbound', 'Input', 'Final OutPut', '1st Yield', 'Final Yield'
]

export function flattenBatchResults(batchResults) {
  const all = []
  ;(batchResults || []).forEach((batch) => {
    const pageUrl = batch.pageUrl || ''
    const orderNo = batch.orderNo || ''
    const formId = batch.formId != null ? batch.formId : ''
    ;(batch.rows || []).forEach((row) => {
      all.push({
        pageUrl,
        orderNo,
        formId,
        process: row.process || '',
        type: row.type || '',
        subProcess: row.subProcess || '',
        pitTime: row.pitTime ?? '',
        outbound: row.outbound ?? '',
        input: row.input ?? '',
        finalOutPut: row.finalOutPut ?? '',
        firstYield: row.firstYield ?? '',
        finalYield: row.finalYield ?? ''
      })
    })
  })
  return all
}

function rowToArray(row) {
  return [
    row.pageUrl,
    row.orderNo,
    row.formId,
    row.process,
    row.type,
    row.subProcess,
    row.pitTime,
    row.outbound,
    row.input,
    row.finalOutPut,
    row.firstYield,
    row.finalYield
  ]
}

export function downloadWorkOrderExcel(filename, batchResults) {
  const flat = flattenBatchResults(batchResults)
  const dataSheet = [DATA_HEADERS, ...flat.map(rowToArray)]
  const wsData = XLSX.utils.aoa_to_sheet(dataSheet)

  const summarySheet = [
    ['页面URL', '工单号', 'FormID', '状态', '数据行数', '错误信息'],
    ...(batchResults || []).map((b) => [
      b.pageUrl || '',
      b.orderNo || '',
      b.formId != null ? b.formId : '',
      b.success ? '成功' : '失败',
      (b.rows || []).length,
      b.error || ''
    ])
  ]
  const wsSummary = XLSX.utils.aoa_to_sheet(summarySheet)

  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, wsData, 'PitTime_Outbound')
  XLSX.utils.book_append_sheet(wb, wsSummary, '拉取汇总')
  XLSX.writeFile(wb, filename.endsWith('.xlsx') ? filename : `${filename}.xlsx`)
}

/** 单工单结果也走同一导出 */
export function downloadRowsExcel(filename, pageUrl, orderNo, formId, rows) {
  downloadWorkOrderExcel(filename, [{
    pageUrl,
    orderNo,
    formId,
    success: true,
    rows: rows || []
  }])
}
