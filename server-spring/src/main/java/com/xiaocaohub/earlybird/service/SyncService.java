package com.xiaocaohub.earlybird.service;

import com.xiaocaohub.earlybird.domain.AlarmRecord;
import com.xiaocaohub.earlybird.domain.Confirmation;
import com.xiaocaohub.earlybird.domain.RingEvent;
import com.xiaocaohub.earlybird.repo.AlarmRecordRepository;
import com.xiaocaohub.earlybird.repo.ConfirmationRepository;
import com.xiaocaohub.earlybird.web.ApiException;
import com.xiaocaohub.earlybird.web.Dtos;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.List;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

/**
 * 同步业务：闹钟配置（整表镜像）与连坐确认事件（追加式）。
 * 两类变更都通过 SSE 广播给同宿舍在线端。
 */
@Service
public class SyncService {

    private final AlarmRecordRepository alarms;
    private final ConfirmationRepository confirmations;
    private final com.xiaocaohub.earlybird.repo.RingEventRepository ringEvents;
    private final com.xiaocaohub.earlybird.repo.DormRepository dorms;
    private final DormService dormService;
    private final SseHub sseHub;

    public SyncService(AlarmRecordRepository alarms, ConfirmationRepository confirmations,
                       com.xiaocaohub.earlybird.repo.RingEventRepository ringEvents,
                       com.xiaocaohub.earlybird.repo.DormRepository dorms,
                       DormService dormService, SseHub sseHub) {
        this.alarms = alarms;
        this.confirmations = confirmations;
        this.ringEvents = ringEvents;
        this.dorms = dorms;
        this.dormService = dormService;
        this.sseHub = sseHub;
    }

    private void requireDorm(String dormId) {
        dormService.getDorm(dormId);
    }

    public void requireMember(String dormId, String userId) {
        dormService.requireMembership(dormId, userId);
    }

    // ============ 闹钟整表镜像 ============

    @Transactional(readOnly = true)
    public List<Dtos.Alarm> getAlarms(String dormId) {
        requireDorm(dormId);
        return alarms.findByDormId(dormId).stream().map(this::toDto).toList();
    }

    @Transactional
    public void replaceAlarms(String dormId, List<Dtos.Alarm> list, String currentUserId) {
        requireDorm(dormId);
        com.xiaocaohub.earlybird.domain.Dorm dorm = dorms.findById(dormId)
                .orElseThrow(() -> new com.xiaocaohub.earlybird.web.ApiException(org.springframework.http.HttpStatus.NOT_FOUND, "宿舍不存在"));
        if (!dorm.getOwnerId().equals(currentUserId)) {
            throw new com.xiaocaohub.earlybird.web.ApiException(org.springframework.http.HttpStatus.FORBIDDEN, "只有宿舍房主（管理端）可以修改闹钟");
        }
        List<AlarmRecord> existing = alarms.findByDormId(dormId);
        java.util.Map<String, AlarmRecord> existingMap = existing.stream()
                .collect(java.util.stream.Collectors.toMap(AlarmRecord::getUuid, a -> a, (k1, k2) -> k1));

        List<AlarmRecord> saved = new java.util.ArrayList<>();
        java.util.Set<String> requestedIds = new java.util.HashSet<>();
        for (Dtos.Alarm a : list) {
            if (a == null || !validAlarm(a)) {
                throw new com.xiaocaohub.earlybird.web.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "闹钟数据格式无效");
            }
            String uuid = (a.uuid() != null && !a.uuid().isBlank()) ? a.uuid() : java.util.UUID.randomUUID().toString();
            if (!requestedIds.add(uuid)) {
                throw new com.xiaocaohub.earlybird.web.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "闹钟标识重复");
            }
            AlarmRecord record = existingMap.get(uuid);
            if (record != null) {
                record.update(a.time(), a.repeatDaysCsv(), a.enabled(), a.label(), a.isGroupAlarm());
                saved.add(alarms.save(record));
                existingMap.remove(uuid);
            } else {
                AlarmRecord newRec = new AlarmRecord(uuid, dormId, a.time(), a.repeatDaysCsv(), a.enabled(), a.label(), a.isGroupAlarm());
                saved.add(alarms.save(newRec));
            }
        }
        for (AlarmRecord leftOver : existingMap.values()) {
            alarms.delete(leftOver);
        }

        sseHub.broadcast(dormId, "alarms_changed",
                java.util.Map.of("alarms", saved.stream().map(this::toDto).toList()));
    }

    // ============ 连坐确认事件 ============

    @Transactional(readOnly = true)
    public List<Dtos.Confirmation> getConfirmations(String dormId) {
        requireDorm(dormId);
        return confirmations.findByDormId(dormId).stream()
                .map(c -> new Dtos.Confirmation(c.getUserId(), c.getRound(), c.getDate(),
                        c.getSessionId(), c.getConfirmedAt()))
                .toList();
    }

    @Transactional
    public void addConfirmation(String dormId, String userId, int round, String date, long sessionId) {
        requireDorm(dormId);
        if (round < 1 || !validDate(date)) {
            throw new com.xiaocaohub.earlybird.web.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "确认日期或轮次无效");
        }
        if (confirmations.existsByDormIdAndSessionIdAndUserId(dormId, sessionId, userId)) {
            return;
        }
        long now = System.currentTimeMillis();
        Confirmation saved = confirmations.save(
                new Confirmation(dormId, userId, round, date, sessionId, now));
        sseHub.broadcast(dormId, "confirmed",
                new Dtos.Confirmation(saved.getUserId(), saved.getRound(), saved.getDate(),
                        saved.getSessionId(), saved.getConfirmedAt()));
    }

    // ============ 叫醒事件（跨端拉铃） ============

    /** 同源合并窗口：同一闹钟两台手机几乎同时触发时共享一个会话号 */
    private static final long RING_COALESCE_WINDOW_MS = 30_000L;

    /** 发起一次叫醒：记录并 SSE 广播，同宿舍其他端据此本地拉响 */
    @Transactional
    public Dtos.RingEventDto addRingEvent(String dormId, int round, String date, String source) {
        requireDorm(dormId);
        if (round < 1 || !validDate(date) || (source != null && source.length() > 40)) {
            throw new com.xiaocaohub.earlybird.web.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "响铃事件数据格式无效");
        }
        long now = System.currentTimeMillis();

        // 同源合并：真实闹钟（非 demo）的双机上报（source 相同、30 秒内）复用已有事件，
        // 保证两台手机拿到同一 triggeredAt 作为确认会话号（确认互认）
        var latest = ringEvents.findTopByDormIdOrderByTriggeredAtDesc(dormId).orElse(null);
        boolean isDemo = source == null || source.startsWith("demo");
        if (!isDemo && latest != null && source.equals(latest.getSource()) &&
                now - latest.getTriggeredAt() < RING_COALESCE_WINDOW_MS) {
            return toDto(latest);
        }

        ringEvents.deleteByDormId(dormId);
        RingEvent saved = ringEvents.save(new RingEvent(dormId, round, date, source, now));
        Dtos.RingEventDto dto = toDto(saved);
        sseHub.broadcast(dormId, "ring_started", dto);
        return dto;
    }

    @Transactional(readOnly = true)
    public Dtos.RingEventDto latestRing(String dormId) {
        requireDorm(dormId);
        return ringEvents.findTopByDormIdOrderByTriggeredAtDesc(dormId)
                .map(this::toDto)
                .orElse(null);
    }

    private Dtos.RingEventDto toDto(RingEvent e) {
        return new Dtos.RingEventDto(e.getRound(), e.getDate(), e.getSource(), e.getTriggeredAt());
    }

    private Dtos.Alarm toDto(AlarmRecord a) {
        return new Dtos.Alarm(a.getUuid(), a.getTime(), a.getRepeatDaysCsv(), a.isEnabled(),
                a.getLabel(), a.isGroupAlarm());
    }

    private boolean validAlarm(Dtos.Alarm alarm) {
        try {
            LocalTime.parse(alarm.time());
        } catch (DateTimeParseException | NullPointerException e) {
            return false;
        }
        String days = alarm.repeatDaysCsv();
        if (days == null || days.length() > 20 || !days.matches("([1-7](,[1-7]){0,6})?")) return false;
        return (alarm.uuid() == null || alarm.uuid().isBlank() || alarm.uuid().length() <= 255)
                && (alarm.label() == null || alarm.label().length() <= 30);
    }

    private boolean validDate(String date) {
        try {
            LocalDate.parse(date);
            return true;
        } catch (DateTimeParseException | NullPointerException e) {
            return false;
        }
    }

    @Scheduled(fixedRate = 86_400_000L, initialDelay = 86_400_000L)
    @Transactional
    public void purgeOldConfirmations() {
        long retentionMillis = 30L * 24 * 60 * 60 * 1000;
        confirmations.deleteByConfirmedAtBefore(System.currentTimeMillis() - retentionMillis);
    }
}
