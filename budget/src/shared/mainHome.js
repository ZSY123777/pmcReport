/** 管理中心主页入口（MPA 在 /main/，勿跳转到裸 `/`） */
export const MAIN_HOME = '/main/'

export function goMainHome() {
  const home = MAIN_HOME
  if (typeof window === 'undefined') return
  if (window.top && window.top !== window) {
    window.top.location.replace(home)
  } else {
    window.location.replace(home)
  }
}
