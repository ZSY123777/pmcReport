/* 线上表格补全：样式、边框、列/行组合。只改预览，不写回文件。 */
(function (root) {
  var THEME = ['#000000', '#FFFFFF', '#44546A', '#E7E6E6', '#5B9BD5', '#ED7D31', '#A5A5A5', '#FFC000', '#4472C4', '#70AD47']
  var BORDER = {
    thin: '1', hair: '2', dotted: '3', dashed: '4', dashDot: '5', dashDotDot: '6',
    double: '7', medium: '8', mediumDashed: '9', mediumDashDot: '10',
    mediumDashDotDot: '11', slantDashDot: '12', thick: '13'
  }
  var BUILTIN_FMT = {
    1: '0', 2: '0.00', 3: '#,##0', 4: '#,##0.00', 9: '0%', 10: '0.00%',
    11: '0.00E+00', 37: '#,##0;(#,##0)', 38: '#,##0.00;(#,##0.00)', 49: '@'
  }
  var FONT = {
    '微软雅黑': 4, '宋体': 5, '黑体': 6, '楷体': 7, '仿宋': 8, '新宋体': 9,
    'Times New Roman': 0, Arial: 1, Tahoma: 2, Verdana: 3
  }
  var HT = { center: 0, left: 1, right: 2 }
  var VT = { center: 0, top: 1, bottom: 2 }

  function attr(source, name) {
    if (!source) return null
    var matched = String(source).match(new RegExp('\\b' + name + '="([^"]*)"'))
    return matched ? matched[1] : null
  }

  function block(xml, tag) {
    var start = xml.indexOf('<' + tag)
    if (start < 0) return ''
    var openEnd = xml.indexOf('>', start)
    var end = xml.indexOf('</' + tag + '>', openEnd)
    if (openEnd < 0 || end < 0) return ''
    return xml.slice(openEnd + 1, end)
  }

  function decodeName(value) {
    return String(value || '')
      .replace(/&amp;/g, '&')
      .replace(/&lt;/g, '<')
      .replace(/&gt;/g, '>')
      .replace(/&quot;/g, '"')
      .replace(/&apos;/g, "'")
  }

  function cssColor(fragment) {
    if (!fragment) return null
    var rgb = attr(fragment, 'rgb')
    if (rgb && rgb.length >= 6) return '#' + rgb.slice(-6).toUpperCase()
    var theme = attr(fragment, 'theme')
    if (theme != null && THEME[Number(theme)]) return THEME[Number(theme)]
    var indexed = attr(fragment, 'indexed')
    if (indexed === '64') return '#000000'
    if (indexed === '65') return '#FFFFFF'
    return null
  }

  function soften(color) {
    if (!color || color.charAt(0) !== '#') return color
    var n = parseInt(color.slice(1), 16)
    if (!isFinite(n)) return color
    var r = (n >> 16) & 255
    var g = (n >> 8) & 255
    var b = n & 255
    var max = Math.max(r, g, b)
    var min = Math.min(r, g, b)
    if (max < 48) return '#8D8478'
    if (max - min < 18 && r >= 176 && r <= 220) return '#E6DFD4'
    return color
  }

  function flagOn(value) {
    return value === '1' || value === 'true'
  }

  function parseStyles(xml) {
    var fonts = block(xml, 'fonts').split('</font>').map(function (part) {
      return {
        bold: part.indexOf('<b') >= 0 || part.indexOf('<b/>') >= 0 || part.indexOf('<b ') >= 0,
        size: Number(attr(part, 'val')) || null,
        color: cssColor(part),
        name: attr(part, 'val') && part.indexOf('<name') >= 0 ? attr(part.slice(part.indexOf('<name')), 'val') : null
      }
    })
    fonts.forEach(function (font, index) {
      var chunk = block(xml, 'fonts').split('</font>')[index] || ''
      var nameAt = chunk.indexOf('<name')
      font.name = nameAt >= 0 ? attr(chunk.slice(nameAt), 'val') : null
      var sizeAt = chunk.indexOf('<sz')
      font.size = sizeAt >= 0 ? Number(attr(chunk.slice(sizeAt), 'val')) || null : null
      var colorAt = chunk.indexOf('<color')
      font.color = colorAt >= 0 ? cssColor(chunk.slice(colorAt)) : null
      font.bold = /<b\b/.test(chunk) || chunk.indexOf('<b/>') >= 0
    })

    var fills = block(xml, 'fills').split('</fill>').map(function (part) {
      if (part.indexOf('patternType="solid"') < 0 && part.indexOf("patternType='solid'") < 0) return null
      var fg = part.indexOf('<fgColor')
      return fg >= 0 ? cssColor(part.slice(fg)) : null
    })

    var borderXml = block(xml, 'borders')
    var borders = []
    borderXml.split('</border>').forEach(function (part) {
      if (part.indexOf('<border') < 0) return
      var sides = {}
      ;['left', 'right', 'top', 'bottom'].forEach(function (side) {
        var at = part.indexOf('<' + side)
        if (at < 0) return
        var slice = part.slice(at, part.indexOf('>', at) + 80)
        var end = part.indexOf('</' + side + '>', at)
        if (end >= 0) slice = part.slice(at, end)
        var style = attr(slice, 'style')
        if (!style || style === 'none' || !BORDER[style]) return
        sides[side] = { style: BORDER[style], color: soften(cssColor(slice) || '#000000') }
      })
      borders.push(sides)
    })

    var numFmts = {}
    block(xml, 'numFmts').split('<numFmt').forEach(function (part) {
      var id = attr(part, 'numFmtId')
      var code = attr(part, 'formatCode')
      if (id && code) numFmts[id] = decodeName(code)
    })

    var xfs = []
    block(xml, 'cellXfs').split('<xf').forEach(function (part) {
      if (part.indexOf('fontId') < 0 && part.indexOf('fillId') < 0) return
      var font = fonts[Number(attr(part, 'fontId'))] || {}
      var fillId = Number(attr(part, 'fillId'))
      var borderId = Number(attr(part, 'borderId'))
      var alignAt = part.indexOf('<alignment')
      var align = alignAt >= 0 ? part.slice(alignAt, part.indexOf('>', alignAt) + 1) : ''
      var numId = attr(part, 'numFmtId')
      xfs.push({
        font: attr(part, 'applyFont') === '0' ? null : font,
        fill: attr(part, 'applyFill') === '0' ? null : (fills[fillId] || null),
        border: attr(part, 'applyBorder') === '0' ? null : (borders[borderId] || null),
        ht: HT[attr(align, 'horizontal')] != null ? HT[attr(align, 'horizontal')] : null,
        vt: VT[attr(align, 'vertical')] != null ? VT[attr(align, 'vertical')] : null,
        wrap: flagOn(attr(align, 'wrapText')),
        format: numFmts[numId] || BUILTIN_FMT[numId] || null
      })
    })
    return xfs
  }

  function colLetters(letters) {
    var n = 0
    var text = String(letters || '').toUpperCase()
    for (var i = 0; i < text.length; i++) n = n * 26 + (text.charCodeAt(i) - 64)
    return n - 1
  }

  function parseSheet(xml, xfs) {
    var summaryRight = !/outlinePr[^>]*summaryRight="0"/.test(xml)
    var summaryBelow = !/outlinePr[^>]*summaryBelow="0"/.test(xml)
    var cols = []
    var colRe = /<(?:[\w-]+:)?col\b([^>]*)\/?>/g
    var colMatch
    while ((colMatch = colRe.exec(xml))) {
      var spec = colMatch[1]
      var min = Number(attr(spec, 'min'))
      var max = Number(attr(spec, 'max'))
      if (!min || !max) continue
      for (var c = min; c <= max; c++) {
        cols[c - 1] = {
          level: Number(attr(spec, 'outlineLevel')) || 0,
          hidden: flagOn(attr(spec, 'hidden')),
          collapsed: flagOn(attr(spec, 'collapsed'))
        }
      }
    }

    var rows = []
    var rowRe = /<(?:[\w-]+:)?row\b([^>]*)>/g
    var rowMatch
    while ((rowMatch = rowRe.exec(xml))) {
      var specRow = rowMatch[1]
      var index = Number(attr(specRow, 'r'))
      if (!index) continue
      rows[index - 1] = {
        level: Number(attr(specRow, 'outlineLevel')) || 0,
        hidden: flagOn(attr(specRow, 'hidden')),
        collapsed: flagOn(attr(specRow, 'collapsed'))
      }
    }

    var cells = {}
    var sidePoints = {}
    var cellRe = /<(?:[\w-]+:)?c\b([^>]*)>/g
    var cellMatch
    while ((cellMatch = cellRe.exec(xml))) {
      var specCell = cellMatch[1]
      var ref = attr(specCell, 'r')
      var styleIndex = attr(specCell, 's')
      if (!ref || styleIndex == null) continue
      var pos = ref.match(/^([A-Za-z]+)(\d+)$/)
      if (!pos) continue
      var xf = xfs[Number(styleIndex)]
      if (!xf) continue
      var r = Number(pos[2]) - 1
      var c = colLetters(pos[1])
      var style = {}
      if (xf.font) {
        if (xf.font.bold) style.bl = 1
        if (xf.font.size) style.fs = xf.font.size
        if (xf.font.color) style.fc = xf.font.color
        if (xf.font.name && FONT[xf.font.name] != null) style.ff = FONT[xf.font.name]
        else if (xf.font.name) style.ff = 4
      }
      if (xf.fill) style.bg = xf.fill
      if (xf.ht != null) style.ht = xf.ht
      if (xf.vt != null) style.vt = xf.vt
      if (xf.wrap) style.tb = 2
      if (xf.format) style.fa = xf.format
      if (Object.keys(style).length) cells[r + ',' + c] = style
      var border = xf.border
      if (!border) continue
      ;['left', 'right', 'top', 'bottom'].forEach(function (side) {
        var edge = border[side]
        if (!edge) return
        var key = side + '|' + edge.style + '|' + edge.color
        if (!sidePoints[key]) sidePoints[key] = []
        sidePoints[key].push([r, c])
      })
    }

    return {
      cols: cols,
      rows: rows,
      cells: cells,
      borders: compressBorders(sidePoints),
      summaryRight: summaryRight,
      summaryBelow: summaryBelow
    }
  }

  function compressBorders(sidePoints) {
    var ranges = []
    Object.keys(sidePoints).forEach(function (key) {
      var parts = key.split('|')
      var side = parts[0]
      var vertical = side === 'left' || side === 'right'
      var buckets = new Map()
      sidePoints[key].forEach(function (point) {
        var fixed = vertical ? point[1] : point[0]
        var along = vertical ? point[0] : point[1]
        var list = buckets.get(fixed)
        if (!list) {
          list = []
          buckets.set(fixed, list)
        }
        list.push(along)
      })
      buckets.forEach(function (along, fixed) {
        along.sort(function (a, b) { return a - b })
        var start = along[0]
        var prev = along[0]
        for (var i = 1; i <= along.length; i++) {
          var next = along[i]
          if (next === prev + 1) {
            prev = next
            continue
          }
          var box = vertical
            ? { r1: start, r2: prev, c1: fixed, c2: fixed }
            : { r1: fixed, r2: fixed, c1: start, c2: prev }
          ranges.push(borderRange(side, parts[1], parts[2], box))
          start = next
          prev = next
        }
      })
    })
    return ranges
  }

  function borderRange(side, style, color, box) {
    var type = side === 'left' ? 'border-left'
      : side === 'right' ? 'border-right'
        : side === 'top' ? 'border-top'
          : 'border-bottom'
    return {
      rangeType: 'range',
      borderType: type,
      style: style,
      color: color,
      range: [{ row: [box.r1, box.r2], column: [box.c1, box.c2] }]
    }
  }

  function sheetPaths(workbookXml, relsXml) {
    var rels = {}
    var relRe = /<Relationship\b([^>]*)\/?>/g
    var relMatch
    while ((relMatch = relRe.exec(relsXml))) {
      var id = attr(relMatch[1], 'Id')
      var target = attr(relMatch[1], 'Target')
      if (id && target) rels[id] = target
    }
    var sheets = []
    var sheetRe = /<(?:[\w-]+:)?sheet\b([^>]*)\/?>/g
    var sheetMatch
    while ((sheetMatch = sheetRe.exec(workbookXml))) {
      var name = decodeName(attr(sheetMatch[1], 'name'))
      var rid = attr(sheetMatch[1], 'id') || (sheetMatch[1].match(/\bid="([^"]+)"/) || [])[1]
      var target = rels[rid]
      if (!name || !target) continue
      var path = target.replace(/^\//, '')
      if (path.indexOf('xl/') !== 0) path = 'xl/' + path.replace(/^\.\//, '')
      sheets.push({ name: name, path: path })
    }
    return sheets
  }

  function read(buffer) {
    if (!root.JSZip) return Promise.resolve(null)
    return root.JSZip.loadAsync(buffer).then(function (zip) {
      return Promise.all([
        zip.file('xl/styles.xml').async('string'),
        zip.file('xl/workbook.xml').async('string'),
        zip.file('xl/_rels/workbook.xml.rels').async('string')
      ]).then(function (parts) {
        var xfs = parseStyles(parts[0])
        var listed = sheetPaths(parts[1], parts[2])
        return Promise.all(listed.map(function (item) {
          var file = zip.file(item.path)
          if (!file) return null
          return file.async('string').then(function (xml) {
            return { name: item.name, look: parseSheet(xml, xfs) }
          })
        })).then(function (parsed) {
          var book = {}
          parsed.forEach(function (item) {
            if (item) book[item.name] = item.look
          })
          return book
        })
      })
    })
  }

  function ensureInner(cell) {
    if (!cell.v || typeof cell.v !== 'object') {
      cell.v = { v: cell.v }
    }
    return cell.v
  }

  function apply(sheets, book) {
    if (!book) return
    sheets.forEach(function (sheet) {
      var look = book[sheet.name]
      if (!look) return
      if (look.borders && look.borders.length) {
        sheet.config = sheet.config || {}
        sheet.config.borderInfo = look.borders
        sheet.showGridLines = 0
      }
      ;(sheet.celldata || []).forEach(function (cell) {
        if (!cell) return
        var style = look.cells[cell.r + ',' + cell.c]
        if (!style) return
        var inner = ensureInner(cell)
        if (style.bg) inner.bg = style.bg
        if (style.bl) inner.bl = 1
        if (style.fs) inner.fs = style.fs
        if (style.ff != null) inner.ff = style.ff
        if (style.fc) inner.fc = style.fc
        if (style.ht != null) inner.ht = style.ht
        if (style.vt != null) inner.vt = style.vt
        if (style.tb) inner.tb = style.tb
        if (style.fa && (!inner.ct || !inner.ct.fa || inner.ct.fa === 'General')) {
          inner.ct = { fa: style.fa, t: inner.ct && inner.ct.t ? inner.ct.t : 'n' }
        }
      })
      sheet._mpsOutline = {
        cols: look.cols,
        rows: look.rows,
        summaryRight: look.summaryRight !== false,
        summaryBelow: look.summaryBelow !== false
      }
    })
  }

  function depth(sheets) {
    var col = 0
    var row = 0
    ;(sheets || []).forEach(function (sheet) {
      var outline = sheet && sheet._mpsOutline
      if (!outline) return
      ;(outline.cols || []).forEach(function (item) {
        if (item && item.level > col) col = item.level
      })
      ;(outline.rows || []).forEach(function (item) {
        if (item && item.level > row) row = item.level
      })
    })
    return { col: col, row: row }
  }

  function groupsOf(items, summaryAfter) {
    var groups = []
    var max = 0
    items.forEach(function (item) {
      if (item && item.level > max) max = item.level
    })
    for (var level = 1; level <= max; level++) {
      var start = null
      for (var i = 0; i <= items.length; i++) {
        var current = items[i] && items[i].level >= level
        if (current && start == null) start = i
        if (!current && start != null) {
          var end = i - 1
          var button = summaryAfter ? end + 1 : start - 1
          var hidden = true
          var exact = false
          for (var k = start; k <= end; k++) {
            if (!items[k] || !items[k].hidden) hidden = false
            if (items[k] && items[k].level === level) exact = true
          }
          if (!exact) {
            start = null
            continue
          }
          groups.push({ level: level, start: start, end: end, button: button, collapsed: hidden })
          start = null
        }
      }
    }
    return groups
  }

  function hiddenMap(sheet, key) {
    var map = {}
    var source = sheet && sheet.config && sheet.config[key]
    if (!source) return map
    Object.keys(source).forEach(function (index) { map[index] = true })
    return map
  }

  function syncHidden(outline, sheet) {
    var colHidden = hiddenMap(sheet, 'colhidden')
    var rowHidden = hiddenMap(sheet, 'rowhidden')
    ;(outline.cols || []).forEach(function (item, index) {
      if (!item) return
      item.hidden = !!colHidden[index]
    })
    ;(outline.rows || []).forEach(function (item, index) {
      if (!item) return
      item.hidden = !!rowHidden[index]
    })
  }

  function activeSheet() {
    if (!root.luckysheet || typeof root.luckysheet.getSheet !== 'function') return null
    return root.luckysheet.getSheet()
  }

  function boxOf(edges, hidden, index) {
    if (hidden[index]) return null
    var visible = 0
    for (var i = 0; i < index; i++) if (!hidden[i]) visible++
    var right = edges[visible]
    if (right == null) return null
    var left = visible === 0 ? 0 : edges[visible - 1]
    return { left: left, right: right, width: right - left }
  }

  function freezeCount(sheet) {
    var frozen = sheet.frozen || {}
    var type = frozen.type || ''
    var col = 0
    var row = 0
    if (type === 'column' || type === 'both' || type === 'rangeColumn' || type === 'rangeBoth') {
      col = frozen.range && frozen.range.column_focus != null ? frozen.range.column_focus + 1 : 0
    }
    if (type === 'row' || type === 'both' || type === 'rangeRow' || type === 'rangeBoth') {
      row = frozen.range && frozen.range.row_focus != null ? frozen.range.row_focus + 1 : 0
    }
    return { col: col, row: row }
  }

  function button(label, title, onClick) {
    var el = document.createElement('button')
    el.type = 'button'
    el.className = 'mps-ol-btn'
    el.textContent = label
    el.title = title
    el.addEventListener('click', function (event) {
      event.preventDefault()
      event.stopPropagation()
      onClick()
    })
    return el
  }

  function rangesOf(indexes) {
    if (!indexes.length) return []
    indexes.sort(function (a, b) { return a - b })
    var out = []
    var start = indexes[0]
    var prev = indexes[0]
    for (var i = 1; i <= indexes.length; i++) {
      var next = indexes[i]
      if (next === prev + 1) {
        prev = next
        continue
      }
      out.push([start, prev])
      start = next
      prev = next
    }
    return out
  }

  function runVisibility(axis, showIndexes, hideIndexes) {
    var queue = []
    rangesOf(showIndexes).forEach(function (range) {
      queue.push({ hide: false, range: range })
    })
    rangesOf(hideIndexes).forEach(function (range) {
      queue.push({ hide: true, range: range })
    })
    var cursor = 0
    function next() {
      if (cursor >= queue.length) {
        mount()
        return
      }
      var step = queue[cursor++]
      var fn = axis === 'col'
        ? (step.hide ? root.luckysheet.hideColumn : root.luckysheet.showColumn)
        : (step.hide ? root.luckysheet.hideRow : root.luckysheet.showRow)
      if (typeof fn !== 'function') {
        next()
        return
      }
      fn(step.range[0], step.range[1], { success: next })
    }
    if (!queue.length) mount()
    else next()
  }

  function toggleGroup(axis, group) {
    var sheet = activeSheet()
    var outline = sheet && sheet._mpsOutline
    if (!outline) return
    syncHidden(outline, sheet)
    var items = axis === 'col' ? outline.cols : outline.rows
    var show = []
    var hide = []
    for (var i = group.start; i <= group.end; i++) {
      if (!items[i] || items[i].level < group.level) continue
      if (group.collapsed) show.push(i)
      else hide.push(i)
    }
    runVisibility(axis, show, hide)
  }

  function applyLevel(axis, level) {
    var sheet = activeSheet()
    var outline = sheet && sheet._mpsOutline
    if (!outline) return
    syncHidden(outline, sheet)
    var items = axis === 'col' ? outline.cols : outline.rows
    var show = []
    var hide = []
    items.forEach(function (item, index) {
      if (!item || !item.level) return
      if (item.level >= level) hide.push(index)
      else show.push(index)
    })
    runVisibility(axis, show, hide)
  }

  function levelButtons(host, axis, max) {
    if (!max) return
    var label = document.createElement('span')
    label.className = 'mps-ol-label'
    label.textContent = axis === 'col' ? '列' : '行'
    host.appendChild(label)
    for (var level = 1; level <= max + 1; level++) {
      (function (n) {
        host.appendChild(button(String(n), (axis === 'col' ? '列' : '行') + '组合 ' + n, function () {
          applyLevel(axis, n)
        }))
      })(level)
    }
  }

  function ensureGutter(id) {
    var el = document.getElementById(id)
    if (el) {
      el.innerHTML = ''
      return el
    }
    el = document.createElement('div')
    el.id = id
    document.body.appendChild(el)
    return el
  }

  function mount() {
    var sheet = activeSheet()
    var outline = sheet && sheet._mpsOutline
    var levels = document.getElementById('mps-outline')
    var colGutter = ensureGutter('mps-col-gutter')
    var rowGutter = ensureGutter('mps-row-gutter')
    if (levels) levels.innerHTML = ''
    if (!outline) {
      colGutter.style.display = 'none'
      rowGutter.style.display = 'none'
      layoutGutters(0, 0)
      return
    }
    syncHidden(outline, sheet)
    var colGroups = groupsOf(outline.cols || [], outline.summaryRight !== false)
    var rowGroups = groupsOf(outline.rows || [], outline.summaryBelow !== false)
    var colMax = 0
    var rowMax = 0
    colGroups.forEach(function (group) { if (group.level > colMax) colMax = group.level })
    rowGroups.forEach(function (group) { if (group.level > rowMax) rowMax = group.level })
    if (levels) {
      levelButtons(levels, 'col', colMax)
      levelButtons(levels, 'row', rowMax)
    }
    colGutter.style.display = colGroups.length ? 'flex' : 'none'
    rowGutter.style.display = rowGroups.length ? 'block' : 'none'
    layoutGutters(colMax, rowMax)
    var colHidden = hiddenMap(sheet, 'colhidden')
    var rowHidden = hiddenMap(sheet, 'rowhidden')
    var colEdges = sheet.visibledatacolumn || []
    var rowEdges = sheet.visibledatarow || []
    var freeze = freezeCount(sheet)
    var frozenW = 0
    if (freeze.col) {
      var edge = boxOf(colEdges, colHidden, freeze.col)
      frozenW = edge ? edge.left : 0
    }
    var frozenH = 0
    if (freeze.row) {
      var rowEdge = boxOf(rowEdges, rowHidden, freeze.row)
      frozenH = rowEdge ? rowEdge.left : 0
    }

    if (colGroups.length) {
      var frozen = document.createElement('div')
      frozen.className = 'mps-gutter-frozen'
      frozen.style.width = frozenW + 'px'
      var scroll = document.createElement('div')
      scroll.className = 'mps-gutter-scroll'
      var track = document.createElement('div')
      track.className = 'mps-gutter-track'
      colGutter.appendChild(frozen)
      scroll.appendChild(track)
      colGutter.appendChild(scroll)
      colGroups.forEach(function (group) {
        var host = group.button < freeze.col ? frozen : track
        var shift = host === track ? frozenW : 0
        var at = group.button
        if (colHidden[at]) at = group.end
        var box = boxOf(colEdges, colHidden, at)
        if (!box) return
        var el = button(group.collapsed ? '+' : '−', group.collapsed ? '展开这一组' : '折叠这一组', function () {
          toggleGroup('col', group)
        })
        el.style.top = ((group.level - 1) * 14 + 1) + 'px'
        el.style.left = (box.left - shift + 2) + 'px'
        host.appendChild(el)
      })
      colGutter._track = track
    }
    if (rowGroups.length) {
      var rowFrozen = document.createElement('div')
      rowFrozen.className = 'mps-gutter-frozen'
      rowFrozen.style.height = frozenH + 'px'
      rowFrozen.style.position = 'relative'
      var rowScroll = document.createElement('div')
      rowScroll.className = 'mps-gutter-scroll'
      rowScroll.style.top = frozenH + 'px'
      var rowTrack = document.createElement('div')
      rowTrack.className = 'mps-gutter-track'
      rowGutter.appendChild(rowFrozen)
      rowScroll.appendChild(rowTrack)
      rowGutter.appendChild(rowScroll)
      rowGroups.forEach(function (group) {
        var host = group.button < freeze.row ? rowFrozen : rowTrack
        var shift = host === rowTrack ? frozenH : 0
        var at = group.button
        if (rowHidden[at]) at = group.end
        var box = boxOf(rowEdges, rowHidden, at)
        if (!box) return
        var el = button(group.collapsed ? '+' : '−', group.collapsed ? '展开这一组' : '折叠这一组', function () {
          toggleGroup('row', group)
        })
        el.style.left = ((group.level - 1) * 14 + 1) + 'px'
        el.style.top = (box.left - shift + 2) + 'px'
        host.appendChild(el)
      })
      rowGutter._track = rowTrack
    }
    syncScroll()
    setTimeout(alignGutters, 0)
  }

  function layoutGutters(colLevels, rowLevels) {
    var colGutter = document.getElementById('mps-col-gutter')
    var rowGutter = document.getElementById('mps-row-gutter')
    var sheetEl = document.getElementById('luckysheet')
    var bar = 40
    var colH = colLevels ? colLevels * 14 + 4 : 0
    var rowW = rowLevels ? Math.max(rowLevels * 14 + 4, 18) : 0
    if (sheetEl) {
      sheetEl.style.marginTop = (bar + colH) + 'px'
      sheetEl.style.height = 'calc(100vh - ' + (bar + colH) + 'px)'
    }
    if (colGutter) colGutter.style.height = colH + 'px'
    if (rowGutter) rowGutter.style.width = rowW + 'px'
    alignGutters()
  }

  function alignGutters() {
    var colGutter = document.getElementById('mps-col-gutter')
    var rowGutter = document.getElementById('mps-row-gutter')
    var cols = document.getElementById('luckysheet-cols-h-c')
    var rows = document.getElementById('luckysheet-rows-h')
    if (colGutter && cols && colGutter.style.display !== 'none') {
      var colBox = cols.getBoundingClientRect()
      var colH = colGutter.offsetHeight || 0
      colGutter.style.left = colBox.left + 'px'
      colGutter.style.width = colBox.width + 'px'
      colGutter.style.top = Math.max(40, colBox.top - colH) + 'px'
    }
    if (rowGutter && rows && rowGutter.style.display !== 'none') {
      var rowBox = rows.getBoundingClientRect()
      rowGutter.style.top = rowBox.top + 'px'
      rowGutter.style.height = rowBox.height + 'px'
      rowGutter.style.left = rowBox.left + 'px'
    }
  }

  function syncScroll() {
    var x = document.getElementById('luckysheet-scrollbar-x')
    var y = document.getElementById('luckysheet-scrollbar-y')
    var colGutter = document.getElementById('mps-col-gutter')
    var rowGutter = document.getElementById('mps-row-gutter')
    if (colGutter && colGutter._track && x) colGutter._track.style.transform = 'translateX(' + (-x.scrollLeft) + 'px)'
    if (rowGutter && rowGutter._track && y) rowGutter._track.style.transform = 'translateY(' + (-y.scrollTop) + 'px)'
    alignGutters()
  }

  function watchScroll() {
    if (watchScroll.bound || typeof document === 'undefined') return
    watchScroll.bound = true
    document.addEventListener('scroll', function (event) {
      var id = event.target && event.target.id
      if (id === 'luckysheet-scrollbar-x' || id === 'luckysheet-scrollbar-y' || id === 'luckysheet-cell-main') {
        syncScroll()
      }
    }, true)
  }

  watchScroll()

  root.MpsSheetLook = {
    read: read,
    apply: apply,
    depth: depth,
    mount: mount,
    parseStyles: parseStyles,
    parseSheet: parseSheet
  }
})(typeof window !== 'undefined' ? window : globalThis)
