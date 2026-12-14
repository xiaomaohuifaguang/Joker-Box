-- Sliding Window atomic rate limiter (single key ZSet, guaranteed finite PEXPIRE)
-- KEYS[1]: rate limit window key (ZSet: score=timestampMs, member=uniqueId)
-- ARGV[1]: permits (max requests in window, >= 1)
-- ARGV[2]: windowMs (window duration in ms, >= 1)
-- ARGV[3]: nowMs (if <= 0, use Redis server TIME to avoid multi-node clock skew)
-- ARGV[4]: memberPrefix (unique request id to avoid millisecond collision)
-- ARGV[5]: requested (permits to consume, >= 1)
-- Returns: {allowed (1|0), remaining, retryAfterMs}

if redis.replicate_commands then
    redis.replicate_commands()
end

local key = KEYS[1]
local permits = tonumber(ARGV[1])
local windowMs = tonumber(ARGV[2])
local nowMs = tonumber(ARGV[3])
local memberPrefix = ARGV[4]
local requested = tonumber(ARGV[5])

if not nowMs or nowMs <= 0 then
    local t = redis.call('TIME')
    nowMs = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
end

local windowStart = nowMs - windowMs
redis.call('ZREMRANGEBYSCORE', key, '-inf', windowStart)

local current = redis.call('ZCARD', key)
local ttlMs = windowMs + 1000

if current + requested <= permits then
    if requested == 1 then
        redis.call('ZADD', key, nowMs, memberPrefix)
    else
        for i = 1, requested do
            redis.call('ZADD', key, nowMs, memberPrefix .. ':' .. i)
        end
    end
    redis.call('PEXPIRE', key, ttlMs)
    return {1, permits - current - requested, 0}
else
    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
    local retryAfterMs = windowMs
    if oldest and oldest[2] then
        retryAfterMs = math.max(1, math.ceil(tonumber(oldest[2]) + windowMs - nowMs))
    end
    redis.call('PEXPIRE', key, ttlMs)
    return {0, math.max(0, permits - current), retryAfterMs}
end
