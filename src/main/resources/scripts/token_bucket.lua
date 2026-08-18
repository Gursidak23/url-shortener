-- Atomic token-bucket rate limiter.
--
-- KEYS[1] = bucket key
-- ARGV[1] = capacity            (max tokens / burst size)
-- ARGV[2] = refillRatePerSec    (tokens added per second)
-- ARGV[3] = nowMillis           (caller clock)
-- ARGV[4] = requested           (tokens to take, usually 1)
-- ARGV[5] = ttlMillis           (idle expiry for the bucket key)
--
-- Returns: { allowed (1/0), remaining (floored) }
--
-- Running this as a single script makes the read-modify-write atomic, which is
-- what makes the limiter correct under concurrency across many app instances.

local capacity   = tonumber(ARGV[1])
local refillRate = tonumber(ARGV[2])
local now        = tonumber(ARGV[3])
local requested  = tonumber(ARGV[4])
local ttl        = tonumber(ARGV[5])

local bucket = redis.call('HMGET', KEYS[1], 'tokens', 'ts')
local tokens = tonumber(bucket[1])
local ts     = tonumber(bucket[2])

if tokens == nil then
  tokens = capacity
  ts = now
end

local elapsed = now - ts
if elapsed < 0 then
  elapsed = 0
end

tokens = math.min(capacity, tokens + (elapsed / 1000.0) * refillRate)

local allowed = 0
if tokens >= requested then
  tokens = tokens - requested
  allowed = 1
end

redis.call('HSET', KEYS[1], 'tokens', tokens, 'ts', now)
redis.call('PEXPIRE', KEYS[1], ttl)

return { allowed, math.floor(tokens) }
