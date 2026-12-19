-- KEYS[1] = active:{eventId} ZSet userId -> 입장 만료 ms
-- KEYS[2] = queue:{eventId}  ZSet userId -> 진입 시각 ms
-- ARGV[1] = now(ms), ARGV[2] = admitUntil(ms), ARGV[3] = batchSize
-- ARGV[4] = expireAt(epoch ms, endAt + 1h)
-- 반환: 이번 회차에 입장시킨 인원

local now = tonumber(ARGV[1])

redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', '(' .. ARGV[1])

local popped = redis.call('ZPOPMIN', KEYS[2], ARGV[3])
local admitted = 0
for i = 1, #popped, 2 do
    local userId = popped[i]
    local current = redis.call('ZSCORE', KEYS[1], userId)
    if not (current and tonumber(current) >= now) then
        redis.call('ZADD', KEYS[1], ARGV[2], userId)
        admitted = admitted + 1
    end
end

if admitted > 0 then
    redis.call('PEXPIREAT', KEYS[1], ARGV[4])
end
return admitted
