export const permissions = {
  product: 'product:edit',
  portfolio: 'portfolio:edit',
  initial: 'review:initial',
  final: 'review:final',
  market: 'market:read',
  orders: 'order:self',
} as const

export const roleLabels: Record<string, string> = {
  ADVISOR: '投顾',
  OPS_REVIEWER: '运营初审',
  COMMITTEE_REVIEWER: '投委会终审',
  CUSTOMER: '客户',
}

export interface CurrentUser {
  id: string
  username: string
  displayName: string
  roles: string[]
  permissions: string[]
}

export function hasPermission(user: CurrentUser | null, permission: string): boolean {
  return user?.permissions.includes(permission) ?? false
}
