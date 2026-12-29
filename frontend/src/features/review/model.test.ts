import { describe, expect, it } from 'vitest'
import { ApiError } from '../../api'
import { decisionError, rejection, reviewError, roundLabel, stateLabel, type Detail, type Round } from './model'

describe('审核结论与提示', () => {
  it('requires an explicit committee rating for approval and a reason for every return', () => {
    expect(decisionError('initial', 'APPROVE', '', '')).toBe('')
    expect(decisionError('initial', 'REJECT', '　 ', '')).toContain('驳回理由')
    expect(decisionError('final', 'APPROVE', '同意', '')).toContain('风险等级')
    expect(decisionError('final', 'REJECT', '资料不完整', '')).toBe('')
    expect(decisionError('final', 'REJECT', '', 'R3')).toContain('驳回理由')
    expect(decisionError('stop', undefined, '', '')).toContain('操作理由')
    expect(decisionError('delist', undefined, '  ', '')).toContain('操作理由')
  })

  it('shows the decision of the current round without reusing the initial comment as a rejection', () => {
    const round = { initial: { decision: 'APPROVE', reason: '同意' } } as Round
    expect(rejection(round)).toBe('')
    expect(roundLabel(round)).toBe('等待终审')
    round.finalReview = { decision: 'REJECT', reason: '评级有误', reviewer: '投委会', at: '', riskLevel: 'R4' }
    expect(rejection(round)).toBe('评级有误')
    expect(roundLabel(round)).toBe('终审驳回')
  })

  it('keeps listing, publishing and suspension separate', () => {
    expect(stateLabel({ status: 'LISTED', listing: null } as Detail)).toBe('已上架 · 暂无发布记录')
    const detail = { status: 'LISTED', listing: { version: 4, listedAt: '2026-12-29T09:30:00Z',
      publishedAt: null, syncedVersion: null, stoppedAt: null } } as Detail
    expect(stateLabel(detail)).toBe('已上架 · 待同步')
    detail.listing!.publishedAt = '2026-12-29T09:30:01Z'
    detail.listing!.syncedVersion = 4
    expect(stateLabel(detail)).toBe('已上架 · 已发布')
    detail.listing!.stoppedAt = '2026-12-29T09:30:02Z'
    expect(stateLabel(detail)).toBe('已上架 · 已停售')
    detail.status = 'DELISTED'
    expect(stateLabel(detail)).toBe('已下架')
  })

  it('surfaces the allocation errors and explains stale actions', () => {
    expect(reviewError(new ApiError(400, 'INVALID_ALLOCATION', '配置无效', 'test', {
      errors: [{ message: '现金超限' }, { message: '基金已出库' }],
    }))).toBe('现金超限；基金已出库')
    expect(reviewError(new ApiError(409, 'CONFLICT', '冲突'))).toContain('重新加载')
  })
})
