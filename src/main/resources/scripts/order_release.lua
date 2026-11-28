-- KEYS[1] = stock:{eventId}
-- KEYS[2] = bought:{eventId}
-- KEYS[3] = reserved:{eventId}
-- KEYS[4] = active:{eventId}

-- ARGV[1] = orderId
-- ARGV[2] = 재고 복원 여부 ("1" / "0")
-- ARGV[3] = 입장권 복원 여부 ("1" / "0")
-- ARGV[4] = now(ms)

local record = redis.call('HGET', KEYS[3], ARGV[1])
if not record then
    return 0
end

local userId, quantity, admitUntil = string.match(record, '^([^:]+):([^:]+):([^:]+)$')
if not userId then
    return redis.error_reply('malformed reservation, orderId=' .. ARGV[1])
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

if ARGV[3] == '1' and tonumber(admitUntil) > tonumber(ARGV[4]) then
    local created = redis.call('EXISTS', KEYS[4]) == 0
    redis.call('ZADD', KEYS[4], 'NX', admitUntil, userId)
    if created then
        redis.call('PEXPIREAT', KEYS[4], admitUntil)
    end
end

return 1
