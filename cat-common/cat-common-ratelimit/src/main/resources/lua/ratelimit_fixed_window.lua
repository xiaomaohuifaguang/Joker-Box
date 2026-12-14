-- Fixed Window atomic rate limiter (single key String counter, guaranteed finite PEXPIRE)
-- KEYS[1]: rate limit counter key
-- ARGV[1]: permits (max requests in window, >= 1)
-- ARGV[2]: windowMs (window duration in ms, >= 1)
-- ARGV[3]: requested (permits to consume, >= 1)
-- Returns: {allowed (1|0), remaining, retryAfterMs}

local key = KEYS[1]
local permits = tonumber(ARGV[1])
local windowMs = tonumber(ARGV[2])
local requested = tonumber(ARGV[3])

local current = tonumber(redis.call('GET', key) or '0')
local pttl = redis.call('PTTL', key)

if current + requested <= permits then
    local newCount = redis.call('INCRBY', key, requested)
    if pttl < 0 then
        redis.call('PEXPIRE', key, windowMs)
    end
    return {1, math.max(0, permits - newCount), 0}
else
    if pttl < 0 then
        redis.call('PEXPIRE', key, windowMs)
        pttl = windowMs
    end
    return {0, math.max(0, permits - current), math.max(1, pttl)}
end
