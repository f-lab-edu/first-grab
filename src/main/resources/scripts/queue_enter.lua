-- KEYS[1] = active:{eventId} ZSet userId -> 입장 만료 ms
-- KEYS[2] = queue:{eventId}  ZSet userId -> 진입 시각 ms
-- ARGV[1] = userId, ARGV[2] = now(ms, 진입 시각 score), ARGV[3] = expireAt(ms)
-- 반환: {1, admitUntil} ADMITTED / {2, rank} WAITING

local admitUntil = redis.call('ZSCORE', KEYS[1], ARGV[1])
if admitUntil and tonumber(admitUntil) >= tonumber(ARGV[2]) then
    return {1, tonumber(admitUntil)}
end

redis.call('ZADD', KEYS[2], 'NX', ARGV[2], ARGV[1])
redis.call('PEXPIREAT', KEYS[2], ARGV[3])
return {2, redis.call('ZRANK', KEYS[2], ARGV[1])}
