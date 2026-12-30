import { describe, expect, it } from 'vitest'
import { visibleModules } from './modules'
import { type CurrentUser, permissions } from './session/model'

describe('module navigation', () => {
  it('derives entries from the same grants as the route guard', () => {
    const fixture: CurrentUser = {
      id: 'test-customer', username: 'test-customer', displayName: '测试客户',
      roles: ['CUSTOMER'], permissions: [permissions.market, permissions.orders],
    }
    expect(visibleModules(fixture).map(item => item.name)).toEqual(['market', 'orders', 'orderRecords'])
    expect(visibleModules(null)).toEqual([])
  })
})
