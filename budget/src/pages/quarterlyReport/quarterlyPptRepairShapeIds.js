/**
 * pptxgenjs 3.12 在同页混用 chart + table 时会重复 cNvPr id，PowerPoint 会提示修复。
 * 仅重写 slide XML，其余 zip 条目原样保留（避免 JSZip 重打包丢二进制）。
 */
import { strFromU8, strToU8, unzipSync, zipSync } from 'fflate'

const SLIDE_PATH = /^ppt\/slides\/slide\d+\.xml$/
const CNVPR_ID = /(<(?:p|c):cNvPr\b[^>]*\bid=")(\d+)(")/g

export function repairSlideShapeIdsXml(xml) {
  let n = 0
  let out = xml.replace(CNVPR_ID, (m, pre, _id, post) => {
    n += 1
    return `${pre}${n}${post}`
  })
  // pptxgen line:{type:'none'} 会留下空 <a:ln></a:ln>，PowerPoint 报内容损坏
  out = out.replace(/<a:ln><\/a:ln>/g, '')
  out = out.replace(/prst="ROUNDED_RECTANGLE"/g, 'prst="roundRect"')
  out = out.replace(/fmla="val 21600000"/g, 'fmla="val 21599999"')
  out = out.replace(/(<a:pPr\b[^>]*\/>)\s*(?=<a:pPr\b)/g, '')
  // 项目分布合计：换成 PowerPoint 原生线性渐变（上浅下深）
  const grad =
    '<a:gradFill><a:gsLst>' +
    '<a:gs pos="0"><a:srgbClr val="EDF5FB"><a:alpha val="88000"/></a:srgbClr></a:gs>' +
    '<a:gs pos="55000"><a:srgbClr val="B4CFE3"><a:alpha val="82000"/></a:srgbClr></a:gs>' +
    '<a:gs pos="100000"><a:srgbClr val="7FA6CC"><a:alpha val="78000"/></a:srgbClr></a:gs>' +
    '</a:gsLst><a:lin ang="5400000" scaled="0"/></a:gradFill>'
  const re =
    /<p:cNvPr id="(\d+)" name="feeTotalGrad_\d+"><\/p:cNvPr><p:cNvSpPr\/><p:nvPr><\/p:nvPr><\/p:nvSpPr><p:spPr>[\s\S]*?(<a:solidFill><a:srgbClr val="CFE0EF"><a:alpha val="\d+"\/><\/a:srgbClr><\/a:solidFill>)/g
  out = out.replace(re, (m, _id, solid) => m.replace(solid, grad))
  // 价值页表头合并块：去掉 addText 默认单元格边框
  // 价值页明细表头：原生合并（gridSpan/rowSpan），不再用覆盖文本块
  out = mergeValueDetailHead(out)
  return out
}

/** slide2 明细表：最后一行表头加 gridSpan/rowSpan；修复交付说明为白底 */
function mergeValueDetailHead(xml) {
  if (!xml.includes('Y26Q1~3下单金额')) return xml
  // 定位包含表头文字的表格区（含 Y26Q4DP 的 a:tbl）
  const tblIdx = xml.indexOf('Y26Q4DP')
  if (tblIdx < 0) return xml
  const tblStart = xml.lastIndexOf('<a:tbl>', tblIdx)
  const tblEnd = xml.indexOf('</a:tbl>', tblIdx)
  if (tblStart < 0 || tblEnd < 0) return xml
  const tbl = xml.slice(tblStart, tblEnd + '</a:tbl>'.length)
  const rows = tbl.split(/(?=<a:tr )/)
  let seen = 0
  const outRows = rows.map((r) => {
    if (!r.startsWith('<a:tr ')) return r
    seen += 1
    if (seen === 1 && r.includes('金额（单位：万元）')) {
      let cells = r.split(/(?=<a:tc>)/)
      let ci = -1
      cells = cells.map((c) => {
        if (!c.startsWith('<a:tc>')) return c
        ci += 1
        if (ci === 0) return c.replace('<a:tc>', '<a:tc rowSpan="2">')
        if (ci === 1) return c.replace('<a:tc>', '<a:tc gridSpan="3">')
        if (ci === 2 || ci === 3) return c.replace('<a:tc>', '<a:tc hMerge="1">')
        if (ci === 4) return c.replace('<a:tc>', '<a:tc gridSpan="4">')
        if (ci === 5 || ci === 6 || ci === 7) return c.replace('<a:tc>', '<a:tc hMerge="1">')
        return c
      })
      return cells.join('')
    }
    if (seen === 2 && r.includes('Y26Q4DP')) {
      let cells = r.split(/(?=<a:tc>)/)
      let ci = -1
      cells = cells.map((c) => {
        if (!c.startsWith('<a:tc>')) return c
        ci += 1
        if (ci === 0) return c.replace('<a:tc>', '<a:tc vMerge="1">')
        return c
      })
      return cells.join('')
    }
    return r
  })
  const white = '<a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill>'
  let body = 0
  const paintedRows = outRows.map((r) => {
    if (!r.startsWith('<a:tr ')) return r
    body += 1
    if (body <= 2) return r
    return r.replace(/<a:tc\b[\s\S]*?<\/a:tc>/g, (cell) => {
      if (cell.includes('<a:solidFill>')) return cell
      if (cell.includes('<a:tcPr')) return cell.replace(/<a:tcPr\b([^>]*)>/, `<a:tcPr$1>${white}`)
      return cell.replace('</a:tc>', `<a:tcPr>${white}</a:tcPr></a:tc>`)
    })
  })
  const newTbl = paintedRows.join('')
  return xml.slice(0, tblStart) + newTbl + xml.slice(tblEnd + '</a:tbl>'.length)
}

/** OPO 饼图：换成 Excel 原生 3D 饼，并给 view3D 俯仰角，避免压成薄饼 */
function injectOpoPie3D(entries) {
  const view3d =
    '<c:view3D><c:rotX val="30"/><c:perspective val="30"/></c:view3D>'
  for (const slideName of Object.keys(entries)) {
    if (!/^ppt\/slides\/slide\d+\.xml$/.test(slideName)) continue
    const slide = strFromU8(entries[slideName])
    if (!slide.includes('name="opo3d"')) continue
    const frameM = slide.match(/name="opo3d"[\s\S]*?<c:chart r:id="(rId\d+)"/)
    if (!frameM) continue
    const relsName = slideName.replace(/slides\/(slide\d+\.xml)$/, 'slides/_rels/$1.rels')
    const rels = entries[relsName] ? strFromU8(entries[relsName]) : ''
    const relM = rels.match(new RegExp(`Id="${frameM[1]}"[^>]*Target="([^"]+)"`))
    if (!relM) continue
    const chartPath = relM[1].replace(/^\//, '').replace(/^(\.\.\/)+/, 'ppt/')
    if (!entries[chartPath]) continue
    let chart = strFromU8(entries[chartPath])
    if (!chart.includes('pie3DChart')) {
      chart = chart
        .replace(/<c:pieChart>/, '<c:pie3DChart>')
        .replace(/<\/c:pieChart>/, '</c:pie3DChart>')
        .replace(/<c:firstSliceAng val="\d+"\/>/, '')
    }
    if (!chart.includes('<c:view3D') && chart.includes('<c:plotArea')) {
      chart = chart.replace('<c:plotArea', `${view3d}<c:plotArea`)
    }
    entries[chartPath] = strToU8(chart)
  }
}

/** 纵轴只留数字：去掉轴线和刻度线 */
function hideValueAxisLine(entries) {
  for (const name of Object.keys(entries)) {
    if (!/^ppt\/charts\/chart\d+\.xml$/.test(name.replace(/\\/g, '/'))) continue
    let chart = strFromU8(entries[name])
    if (!chart.includes('<c:lineChart') && !chart.includes('<c:barChart')) continue
    chart = chart.replace(/<c:valAx>([\s\S]*?)<\/c:valAx>/g, (block) => {
      let body = block.replace(/<c:spPr>[\s\S]*?<\/c:spPr>/, '')
      body = body.replace(/<c:majorTickMark val="[^"]*"\/>/, '<c:majorTickMark val="none"/>')
      body = body.replace(/<c:minorTickMark val="[^"]*"\/>/, '<c:minorTickMark val="none"/>')
      if (!body.includes('<c:majorTickMark')) {
        body = body.replace('</c:valAx>', '<c:majorTickMark val="none"/><c:minorTickMark val="none"/></c:valAx>')
      }
      return body.replace('</c:valAx>', '<c:spPr><a:ln><a:noFill/></a:ln></c:spPr></c:valAx>')
    })
    entries[name] = strToU8(chart)
  }
}

function repairBuffer(input) {
  const u8 = input instanceof Uint8Array ? input : new Uint8Array(input)
  const entries = unzipSync(u8)
  const out = {}
  for (const [rawName, bytes] of Object.entries(entries)) {
    const name = rawName.replace(/\\/g, '/')
    if (SLIDE_PATH.test(name)) {
      const xml = repairSlideShapeIdsXml(strFromU8(bytes))
      out[rawName] = strToU8(xml)
    } else {
      out[rawName] = bytes
    }
  }
  injectOpoPie3D(out)
  hideValueAxisLine(out)
  return zipSync(out, { level: 6 })
}

export async function repairPptxBlob(blob) {
  const buf = await blob.arrayBuffer()
  const fixed = repairBuffer(buf)
  return new Blob([fixed], {
    type: 'application/vnd.openxmlformats-officedocument.presentationml.presentation'
  })
}

export async function repairPptxBuffer(buffer) {
  return Buffer.from(repairBuffer(buffer))
}
