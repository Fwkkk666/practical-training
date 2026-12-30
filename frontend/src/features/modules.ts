import { type CurrentUser, hasPermission, permissions } from './session/model'

export const modules = [
  { name: 'products', path: '/advisor/products', title: '产品草稿',
    description: '创建组合产品、导入策略组合和编辑草稿。', grants: [permissions.product] },
  { name: 'portfolio', path: '/advisor/portfolio', title: '基金配置',
    description: '选择备选基金、设置目标权重和校验现金比例。', grants: [permissions.portfolio] },
  { name: 'review', path: '/review', title: '产品审核',
    description: '查看当前审核环节的待办和历史记录。', grants: [permissions.initial, permissions.final] },
  { name: 'market', path: '/market', title: '产品专区',
    description: '浏览已发布的组合产品及获准披露的详情。', grants: [permissions.market] },
  { name: 'orders', path: '/orders', title: '我的订购',
    description: '检查适当性并进行模拟签约。', grants: [permissions.orders] },
  { name: 'orderRecords', path: '/orders/records', title: '我的签约记录',
    description: '查看本人的模拟签约回执和已确认文件。', grants: [permissions.orders] },
] as const

export function allows(user: CurrentUser | null, grants: readonly string[]) {
  return grants.some(permission => hasPermission(user, permission))
}

export function visibleModules(user: CurrentUser | null) {
  return modules.filter(item => allows(user, item.grants))
}
