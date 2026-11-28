package com.xiaocaohub.earlybird.web;

import com.xiaocaohub.earlybird.service.SseHub;
import com.xiaocaohub.earlybird.service.SyncService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/** 同步接口：闹钟整表镜像 / 连坐确认事件 / SSE 事件流 */
@RestController
@RequestMapping("/api/dorms")
public class SyncController {

    private final SyncService syncService;
    private final SseHub sseHub;

    public SyncController(SyncService syncService, SseHub sseHub) {
        this.syncService = syncService;
        this.sseHub = sseHub;
    }

    public record AlarmsRequest(List<Dtos.Alarm> alarms) {
    }

    public record ConfirmRequest(int round, String date, Long sessionId) {
    }

    public record RingRequest(Integer round, String date, String source) {
    }

    private String currentUserId() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    // ============ 闹钟整表镜像 ============

    @GetMapping("/{id}/alarms")
    public Dtos.AlarmsResponse getAlarms(@PathVariable String id) {
        syncService.requireMember(id, currentUserId());
        return new Dtos.AlarmsResponse(syncService.getAlarms(id));
    }

    @PostMapping("/{id}/alarms")
    public Dtos.OkResponse replaceAlarms(@PathVariable String id, @RequestBody AlarmsRequest req) {
        syncService.replaceAlarms(id, req.alarms() == null ? List.of() : req.alarms(), currentUserId());
        return new Dtos.OkResponse(true);
    }

    // ============ 连坐确认事件 ============

    @GetMapping("/{id}/confirmations")
    public Dtos.ConfirmationsResponse getConfirmations(@PathVariable String id) {
        syncService.requireMember(id, currentUserId());
        return new Dtos.ConfirmationsResponse(syncService.getConfirmations(id));
    }

    @PostMapping("/{id}/confirmations")
    public Dtos.OkResponse addConfirmation(@PathVariable String id, @RequestBody ConfirmRequest req) {
        syncService.requireMember(id, currentUserId());
        long sessionId = req.sessionId() != null ? req.sessionId() : 0L;
        syncService.addConfirmation(id, currentUserId(), req.round(), req.date(), sessionId);
        return new Dtos.OkResponse(true);
    }

    // ============ SSE 事件流 ============

    @GetMapping("/{id}/events")
    public SseEmitter events(@PathVariable String id) {
        syncService.requireMember(id, currentUserId());
        return sseHub.subscribe(id);
    }

    // ============ 叫醒事件（跨端拉铃） ============

    @PostMapping("/{id}/ring")
    public Dtos.RingEventDto triggerRing(@PathVariable String id,
                                         @RequestBody(required = false) RingRequest req) {
        syncService.requireMember(id, currentUserId());
        int round = (req != null && req.round() != null) ? req.round() : 1;
        String date = (req != null && req.date() != null)
                ? req.date()
                : java.time.LocalDate.now().toString();
        String source = req != null ? req.source() : null;
        return syncService.addRingEvent(id, round, date, source);
    }

    @GetMapping("/{id}/ring")
    public java.util.Map<String, Object> latestRing(@PathVariable String id) {
        syncService.requireMember(id, currentUserId());
        Dtos.RingEventDto event = syncService.latestRing(id);
        return event == null ? java.util.Map.of() : java.util.Map.of("event", event);
    }
}
