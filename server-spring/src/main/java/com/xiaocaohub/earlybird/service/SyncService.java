package com.xiaocaohub.earlybird.service;

import com.xiaocaohub.earlybird.domain.AlarmRecord;
import com.xiaocaohub.earlybird.domain.Confirmation;
import com.xiaocaohub.earlybird.repo.AlarmRecordRepository;
import com.xiaocaohub.earlybird.repo.ConfirmationRepository;
import com.xiaocaohub.earlybird.web.ApiException;
import com.xiaocaohub.earlybird.web.Dtos;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 同步业务：闹钟配置（整表镜像）与连坐确认事件（追加式）。
 * 两类变更都通过 SSE 广播给同宿舍在线端。
 */
@Service
public class SyncService {

    private final AlarmRecordRepository alarms;
    private final ConfirmationRepository confirmations;
    private final DormService dormService;
    private final SseHub sseHub;

    public SyncService(AlarmRecordRepository alarms, ConfirmationRepository confirmations,
                       DormService dormService, SseHub sseHub) {
        this.alarms = alarms;
        this.confirmations = confirmations;
        this.dormService = dormService;
        this.sseHub = sseHub;
    }

    private void requireDorm(String dormId) {
        dormService.getDorm(dormId);
    }

    // ============ 闹钟整表镜像 ============

    @Transactional(readOnly = true)
    public List<Dtos.Alarm> getAlarms(String dormId) {
        requireDorm(dormId);
        return alarms.findByDormId(dormId).stream().map(this::toDto).toList();
    }

    @Transactional
    public void replaceAlarms(String dormId, List<Dtos.Alarm> list) {
        requireDorm(dormId);
        alarms.deleteByDormId(dormId);
        List<AlarmRecord> saved = list.stream()
                .map(a -> new AlarmRecord(dormId, a.time(), a.repeatDaysCsv(),
                        a.enabled(), a.label(), a.isGroupAlarm()))
                .map(alarms::save)
                .toList();
        sseHub.broadcast(dormId, "alarms_changed",
                java.util.Map.of("alarms", saved.stream().map(this::toDto).toList()));
    }

    // ============ 连坐确认事件 ============

    @Transactional(readOnly = true)
    public List<Dtos.Confirmation> getConfirmations(String dormId) {
        requireDorm(dormId);
        return confirmations.findByDormId(dormId).stream()
                .map(c -> new Dtos.Confirmation(c.getUserId(), c.getRound(), c.getDate(), c.getConfirmedAt()))
                .toList();
    }

    @Transactional
    public void addConfirmation(String dormId, String userId, int round, String date) {
        requireDorm(dormId);
        long now = System.currentTimeMillis();
        Confirmation saved = confirmations.save(new Confirmation(dormId, userId, round, date, now));
        sseHub.broadcast(dormId, "confirmed",
                new Dtos.Confirmation(saved.getUserId(), saved.getRound(), saved.getDate(), saved.getConfirmedAt()));
    }

    private Dtos.Alarm toDto(AlarmRecord a) {
        return new Dtos.Alarm(a.getTime(), a.getRepeatDaysCsv(), a.isEnabled(),
                a.getLabel(), a.isGroupAlarm());
    }
}
