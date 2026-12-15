import { softAlert } from './softAlert'

/**
 * ONLYOFFICE 保存后轮询 /last-save（禁止新增行、机种格被拒、成功弹窗）。
 * 个人页与汇总存档弹窗共用。
 */
export function createArrivalPlanOoSavePoll (ctx) {
  const state = {
    awaiting: false,
    waitStartedAt: 0,
    deadlineTimer: null,
    watchTimer: null,
    checking: false,
    lastKnownAt: null,
    lastNotifiedAt: null
  }

  function getArchiveId () {
    return typeof ctx.getArchiveId === 'function' ? ctx.getArchiveId() : null
  }

  function clearSavingOverlay () {
    if (typeof ctx.onSavingChange === 'function') {
      ctx.onSavingChange(false, '')
    }
  }

  function finish () {
    state.awaiting = false
    if (state.deadlineTimer) {
      clearTimeout(state.deadlineTimer)
      state.deadlineTimer = null
    }
    clearSavingOverlay()
  }

  function isThisAttempt (at) {
    if (at == null) return false
    if (state.waitStartedAt) {
      return at >= state.waitStartedAt - 15000
    }
    return at !== state.lastKnownAt
  }

  function markNotified (at) {
    state.lastKnownAt = at
    state.lastNotifiedAt = at
  }

  function blockedInsertLine (b) {
    if (b && b.message) return String(b.message)
    const pn = (b && b.partNo) ? String(b.partNo).trim() : ''
    if (pn) return `料号${pn} 禁止新增到料行，请联系管理员添加`
    return '禁止新增到料行，请联系管理员添加'
  }

  function alertBlockedInserts (blocked) {
    if (!blocked || !blocked.length) return Promise.resolve()
    const lines = blocked.slice(0, 10).map(blockedInsertLine)
    const more = blocked.length > 10 ? `\n…还有 ${blocked.length - 10} 处` : ''
    return softAlert(
      `${lines.join('\n')}${more}\n\n本次未写入总表，当前表格上的改动都还在。\n`
      + '请删掉误增的到料行后再保存。',
      '禁止新增到料行',
      'info'
    )
  }

  async function alertBlockedModelEdits (blockedModel) {
    if (!blockedModel || !blockedModel.length) return
    const lines = blockedModel.slice(0, 10).map((b) => {
      let s = ''
      if (b.sheet) s += `SHEET ${b.sheet}`
      if (b.partNo) s += `${s ? ' · ' : ''}料号 ${b.partNo}`
      if (b.oldValue != null || b.newValue != null) {
        s += `${s ? '\n' : ''}  「${b.oldValue ?? ''}」→「${b.newValue ?? ''}」`
      }
      return s
    })
    await softAlert(
      `${lines.join('\n\n')}\n\n机种格只允许改「到料计划」后面的编号，不能改成别的名字。`,
      '机种格改动被拒绝',
      'warning'
    )
  }

  async function checkLastSave () {
    const id = getArchiveId()
    // watch 模式（未点保存）也要能收到校验报错，所以不能只认 awaiting
    if (!id || state.checking) return
    if (!state.awaiting && !state.watchTimer) return
    state.checking = true
    try {
      const res = await ctx.getLastSave(id)
      const d = res.data?.data
      if (!d || !d.mine) return
      const at = d.at
      // watch 模式没有 waitStartedAt，用 lastKnownAt 判「是否新结果」即可
      if (state.awaiting ? !isThisAttempt(at) : at === state.lastKnownAt) return
      if (state.lastNotifiedAt === at) return

      const blocked = d.blockedInserts || []
      const saveType = String(d.type || '')
      const accepted = saveType === 'queued' || saveType === 'checking'
        || saveType === 'processing' || saveType === 'saving'
      if (accepted) {
        if (!state.awaiting || state.lastNotifiedAt === at) return
        markNotified(at)
        clearSavingOverlay()
        await softAlert(
          '您的改动已提交。\n\n'
          + '后台正在排队写入总表（无需在本页等待）；若校验未通过会再提示。\n\n'
          + '请点击「确定」。',
          '已提交',
          'info'
        )
        return
      }
      const isSuccess = saveType === 'merged' || saveType === 'all'

      if (saveType === 'modelRejected') {
        markNotified(at)
        finish()
        await alertBlockedModelEdits(d.blockedModelEdits || [])
        return
      }

      if (saveType === 'rejected' || blocked.length) {
        markNotified(at)
        finish()
        await alertBlockedInserts(
          blocked.length ? blocked : [{ message: '禁止新增到料行，本次保存已取消。' }])
        return
      }

      if (isSuccess && state.awaiting) {
        if (state.lastNotifiedAt !== at) markNotified(at)
        finish()
      }
    } catch (e) {
      /* 轮询失败不打扰 */
    } finally {
      state.checking = false
    }
  }

  function schedulePoll () {
    if (state.deadlineTimer) {
      clearTimeout(state.deadlineTimer)
    }
    state.deadlineTimer = setTimeout(async () => {
      if (!state.awaiting) return
      // 后台合并已改为「立即应答 DS + 异步落盘」，正常 5～20 秒就有结果，
      // 所以这里密集短轮询，不再等 2 分钟。
      for (let i = 0; i < 40; i++) {
        await checkLastSave()
        if (!state.awaiting) return
        await new Promise((r) => { setTimeout(r, 1500) })
      }
      if (!state.awaiting) return
      finish()
    }, 3000)
    ;[0, 500, 1000, 1500, 2500, 4000, 6000, 9000, 12000, 18000, 25000, 35000, 50000,
      65000, 80000].forEach((ms) => {
      setTimeout(() => {
        if (state.awaiting) checkLastSave()
      }, ms)
    })
    ;[0, 500, 1000, 1500, 2500, 4000, 6000, 9000, 12000, 18000, 25000, 35000, 50000,
      65000, 80000, 95000, 110000].forEach((ms) => {
      setTimeout(() => {
        if (state.awaiting) checkLastSave()
      }, ms)
    })
  }

  function onSaveSignal () {
    const fresh = !state.awaiting
    state.awaiting = true
    if (fresh) {
      state.waitStartedAt = Date.now()
    }
    if (typeof ctx.onSavingChange === 'function') {
      ctx.onSavingChange(true, '正在核对…')
    }
    if (fresh || !state.deadlineTimer) {
      schedulePoll()
    }
  }

  /**
   * 「后台校验」轮询：即便用户没点保存，也要能收到「插行/改非到料行」的报错。
   *
   * <p>ONLYOFFICE 会自己把改动落盘并回调我们；后端跑完校验会把结果写进
   * last-save。这里定时拉一下，发现 rejected / blocked 就立刻弹框，
   * 而不是等用户点保存才告知。</p>
   */
  function startWatch () {
    if (state.watchTimer) return
    // 先拉一次建立基线：只弹「之后新产生的」错误，不翻旧账
    ;(async () => {
      const id = getArchiveId()
      if (!id) return
      try {
        const res = await ctx.getLastSave(id)
        const d = res.data?.data
        if (d && d.mine && d.at != null) {
          state.lastKnownAt = d.at
          state.lastNotifiedAt = d.at
        }
      } catch (e) { /* 忽略 */ }
    })()
    state.watchTimer = setInterval(checkLastSave, 4000)
  }

  function dispose () {
    if (state.watchTimer) {
      clearInterval(state.watchTimer)
      state.watchTimer = null
    }
    finish()
  }

  return { onSaveSignal, startWatch, dispose }
}