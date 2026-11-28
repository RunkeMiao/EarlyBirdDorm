package com.xiaocaohub.earlybird.service;

import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SSE 连接管理与广播：同一宿舍的在线连接共享事件流
 * （member_joined / member_left / alarms_changed / confirmed）。
 */
@Component
public class SseHub {

    private final ConcurrentHashMap<String, Set<SseEmitter>> clients = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String dormId) {
        SseEmitter emitter = new SseEmitter(30 * 60_000L);
        clients.computeIfAbsent(dormId, k -> ConcurrentHashMap.newKeySet()).add(emitter);
        Runnable remove = () -> {
            Set<SseEmitter> set = clients.get(dormId);
            if (set != null) {
                set.remove(emitter);
            }
        };
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
        try {
            emitter.send(SseEmitter.event().name("hello").data(java.util.Map.of("dormId", dormId)));
        } catch (IOException ignored) {
        }
        return emitter;
    }

    public void broadcast(String dormId, String event, Object payload) {
        Set<SseEmitter> set = clients.get(dormId);
        if (set == null) {
            return;
        }
        for (SseEmitter emitter : set) {
            try {
                emitter.send(SseEmitter.event().name(event).data(payload));
            } catch (Exception e) {
                set.remove(emitter);
            }
        }
    }

    /** 定时发送心跳，避免移动网络或 IPv6 反向代理关闭空闲连接。 */
    @Scheduled(fixedRate = 25_000)
    public void heartbeat() {
        clients.forEach((dormId, set) -> {
            for (SseEmitter emitter : set) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (Exception e) {
                    set.remove(emitter);
                }
            }
            if (set.isEmpty()) clients.remove(dormId, set);
        });
    }
}
