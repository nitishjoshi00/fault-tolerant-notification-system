-- One bucket per channel. It fills at `rate` tokens a second up to `burst`, and each send takes one.
-- Redis runs a script as one step, so ten copies of the app can share the bucket without taking the same token.
--
-- When the bucket is empty the caller still takes a token, and the count goes below zero. That works like the
-- numbered slips at a deli counter: everybody has a fixed place, and nobody can push in.
-- Returns how many milliseconds the caller has to wait for its turn, 0 for "go now".
local rate, burst = tonumber(ARGV[1]), tonumber(ARGV[2])
local time = redis.call('TIME')
local now = time[1] * 1000 + math.floor(time[2] / 1000)

local bucket = redis.call('HMGET', KEYS[1], 'tokens', 'at')
local tokens = tonumber(bucket[1]) or burst
local at = tonumber(bucket[2]) or now
tokens = math.min(burst, tokens + math.max(0, now - at) * rate / 1000) - 1

redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'at', now)
-- Forget the bucket once it would be full again anyway.
redis.call('PEXPIRE', KEYS[1], math.ceil((burst - tokens) * 1000 / rate) + 1000)
if tokens >= 0 then
    return 0
end
return math.ceil(-tokens * 1000 / rate)
