import { describe, expect, it } from 'vitest'

import { isBoundaryPath, isIpOrCidr } from '@/lib/client-boundary'

describe('isIpOrCidr', () => {
  it.each(['203.0.113.7', '0.0.0.0/0', '10.16.0.0/12', '2001:db8::/32', '::1', '::ffff:10.0.0.1', '2001:db8::1/128'])(
    'accepts %s',
    text => {
      expect(isIpOrCidr(text)).toBe(true)
    }
  )

  it.each([
    '999.999.999.999/99',
    '256.1.1.1',
    '01.2.3.4',
    '10.0.0.0/33',
    '1.2.3.4/',
    '1.2.3.4/8/8',
    '::::/1',
    '1::2::3',
    '::1/129',
    'fe80::1%eth0',
    '[::1]',
    'localhost'
  ])('rejects %s', text => {
    expect(isIpOrCidr(text)).toBe(false)
  })

  it('rejects ranges on IPv4-mapped IPv6, which would cover far more than the IPv4 range', () => {
    expect(isIpOrCidr('::ffff:10.0.0.0/8')).toBe(false)
    expect(isIpOrCidr('::ffff:a00:0/104')).toBe(false)
  })
})

describe('isBoundaryPath', () => {
  it('accepts Ant-style paths starting with a slash', () => {
    expect(isBoundaryPath('/system/**')).toBe(true)
  })

  it('rejects paths without a leading slash or with whitespace', () => {
    expect(isBoundaryPath('system/**')).toBe(false)
    expect(isBoundaryPath('/system /user')).toBe(false)
  })
})
