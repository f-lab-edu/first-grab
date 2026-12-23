-- KEYS[1] = stock:{eventId}
-- KEYS[2] = bought:{eventId}
-- KEYS[3] = reserved:{eventId}  Hash orderId -> "userId:quantity:admitUntil:expireAt"
-- KEYS[4] = active:{eventId}
-- KEYS[5] = queue:{eventId}

-- ARGV[1] = orderId
-- ARGV[2] = 재고 복원 여부 ("1" / "0")
-- ARGV[3] = 입장권 복원 여부 ("1" / "0")
-- ARGV[4] = now(ms)

local record = redis.call('HGET', KEYS[3], ARGV[1])
if not record then
    return 0
end

local userId, quantity, admitUntil, expireAt = string.match(record, '^(%d+):(%d+):(%d+):(%d+)$')
if not userId then
    return redis.error_reply('malformed reservation, orderId=' .. ARGV[1])
end

local quantityNum = tonumber(quantity)
local admitUntilMs = tonumber(admitUntil)
local expireAtMs = tonumber(expireAt)
if quantityNum <= 0 or expireAtMs <= admitUntilMs then
    return redis.error_reply('invalid reservation, orderId=' .. ARGV[1])
end

redis.call('HDEL', KEYS[3], ARGV[1])

if ARGV[2] == '1' and redis.call('EXISTS', KEYS[1]) == 1 then
    redis.call('INCRBY', KEYS[1], quantity)
end

if redis.call('HEXISTS', KEYS[2], userId) == 1 then
    if redis.call('HINCRBY', KEYS[2], userId, -tonumber(quantity)) <= 0 then
        redis.call('HDEL', KEYS[2], userId)
    end
end

if ARGV[3] == '1' and admitUntilMs > tonumber(ARGV[4]) then
    redis.call('ZADD', KEYS[4], 'NX', admitUntil, userId)
    redis.call('PEXPIREAT', KEYS[4], expireAt)
    redis.call('ZREM', KEYS[5], userId)
end

return 1
