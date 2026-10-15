/** @deprecated 产销汇总权限已并入门户「角色可见页面」pageKey：modelProdSales / modelProdSalesManager */
export async function listMpsPageManagers() {
  return []
}

/** @deprecated 请到用户管理 → 权限管理 → 角色可见页面配置 */
export async function saveMpsPageManagers() {
  throw new Error('产销汇总权限请在「角色可见页面」中授权「产销汇总（普通/管理）」')
}
