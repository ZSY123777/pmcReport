export function validatePassword(raw) {
  const p = String(raw || '')
  if (!p) return '请填写密码'
  if (p.length < 8) return '密码至少 8 位'
  let upper = false
  let lower = false
  let digit = false
  for (let i = 0; i < p.length; i++) {
    const c = p.charAt(i)
    if (c >= 'A' && c <= 'Z') upper = true
    else if (c >= 'a' && c <= 'z') lower = true
    else if (c >= '0' && c <= '9') digit = true
  }
  if (!upper || !lower || !digit) {
    return '密码须同时包含大写字母、小写字母和数字'
  }
  return ''
}
