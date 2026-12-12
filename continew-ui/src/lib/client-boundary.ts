const IPV4_PATTERN = /^(?:(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$/
const IPV6_CHARS_PATTERN = /^[\da-fA-F:.]+$/
const PREFIX_PATTERN = /^\d{1,3}$/

/**
 * Whether `text` is a client IP whitelist entry the backend `IpRange` accepts: a strict dotted
 * IPv4 without leading zeros or an IPv6 literal, optionally with a prefix up to 32 / 128.
 * IPv4-mapped IPv6 is only accepted as a single address; ranges must be written in IPv4 form.
 */
export function isIpOrCidr(text: string) {
  const [address, prefix, ...rest] = text.split('/')
  if (rest.length > 0 || (prefix !== undefined && !PREFIX_PATTERN.test(prefix))) return false
  if (!address.includes(':')) {
    return IPV4_PATTERN.test(address) && (prefix === undefined || Number(prefix) <= 32)
  }
  if (!IPV6_CHARS_PATTERN.test(address)) return false
  let host: string
  try {
    host = new URL(`http://[${address}]`).hostname
  } catch {
    return false
  }
  if (prefix === undefined) return true
  return !host.startsWith('[::ffff:') && Number(prefix) <= 128
}

/** Whether `text` is an Ant-style API path the backend accepts: starts with `/`, no whitespace. */
export function isBoundaryPath(text: string) {
  return text.startsWith('/') && !/\s/.test(text)
}
