-- Token Bucket atomic rate limiter (single key, guaranteed finite PEXPIRE)
-- KEYS[1]: rate limit bucket key (Hash: tokens, ts)
-- ARGV[1]: capacity (max burst tokens, >= 1)
-- ARGV[2]: refillRatePerMs (tokens per millisecond, > 0)
-- ARGV[3]: nowMs (if <= 0, use Redis server TIME to avoid multi-node clock skew)
-- ARGV[4]: requested (tokens to consume, >= 1)
-- ARGV[5]: ttlMs (expiration in ms, > 0)
-- Returns: {allowed (1|0), remaining, retryAfterMs}

if redis.replicate_commands then
    redis.replicate_commands()
end

local key = KEYS[1]
local capacity = tonumber(ARGV[1])
local rate = tonumber(ARGV[2])
local nowMs = tonumber(ARGV[3])
local requested = tonumber(ARGV[4])
local ttlMs = tonumber(ARGV[5])

if not nowMs or nowMs <= 0 then
    local t = redis.call('TIME')
    nowMs = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
end

local data = redis.call('HMGET', key, 'tokens', 'ts')
local tokens = tonumber(data[1])
local lastTs = tonumber(data[2])

if not tokens or not lastTs then
    tokens = capacity
    lastTs = nowMs
else
    local delta = nowMs - lastTs
    if delta > 0 then
        tokens = math.min(capacity, tokens + delta * rate)
        lastTs = nowMs
    end
end

if tokens >= requested then
    local remaining = tokens - requested
    redis.call('HSET', key, 'tokens', string.format('%.6f', remaining), 'ts', tostring(lastTs))
    redis.call('PEXPIRE', key, ttlMs)
    return {1, math.floor(remaining), 0}
else
    local deficit = requested - tokens
    local retryAfterMs = math.max(1, math.ceil(deficit / rate))
    local pttl = redis.call('PTTL', key)
    if pttl < 0 then
        redis.call('PEXPIRE', key, ttlMs)
    end
    return {0, math.floor(tokens), retryAfterMs}
end
