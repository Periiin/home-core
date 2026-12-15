package com.turtlewiki.homecore.auth;

import com.turtlewiki.homecore.common.BizException;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LoginAttemptService {

    private static final int MAX_ATTEMPTS = 5;
    private static final long WINDOW_MS = 15 * 60 * 1000L;

    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();
    private final Map<String, Long> lockedUntil = new ConcurrentHashMap<>();

    public void check(String key) {
        Long until = lockedUntil.get(key);
        if (until == null) {
            return;
        }
        if (until > System.currentTimeMillis()) {
            throw new BizException(429, "尝试次数过多，请 15 分钟后再试");
        }
        lockedUntil.remove(key);
    }

    public void onFailure(String key) {
        long now = System.currentTimeMillis();
        Deque<Long> queue = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (queue) {
            queue.addLast(now);
            while (!queue.isEmpty() && queue.peekFirst() < now - WINDOW_MS) {
                queue.pollFirst();
            }
            if (queue.size() >= MAX_ATTEMPTS) {
                lockedUntil.put(key, now + WINDOW_MS);
                queue.clear();
            }
        }
    }

    public void onSuccess(String key) {
        attempts.remove(key);
        lockedUntil.remove(key);
    }
}
