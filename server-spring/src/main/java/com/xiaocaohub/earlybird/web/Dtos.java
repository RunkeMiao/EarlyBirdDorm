package com.xiaocaohub.earlybird.web;

import java.util.List;

/**
 * 接口层的数据传输对象（JSON 形状与旧版 server.js 契约逐字段一致，
 * 保证 Android 客户端零改动）。
 */
public final class Dtos {

    private Dtos() {
    }

    /** 对外暴露的用户信息（不含密码摘要） */
    public record User(String id, String username, String nickname) {
    }

    public record Dorm(String id, String name, String inviteCode, String ownerId, long createdAt) {
    }

    public record Member(String userId, String nickname, boolean isOwner, long joinedAt) {
    }

    public record Alarm(String uuid, String time, String repeatDaysCsv, boolean enabled, String label, boolean isGroupAlarm) {
    }

    public record Confirmation(String userId, int round, String date, long sessionId, long confirmedAt) {
    }

    /** 叫醒事件：一端发起响铃，其他端据此本地拉响 */
    public record RingEventDto(int round, String date, String source, long triggeredAt) {
    }

    public record AuthResponse(User user, String token) {
    }

    public record DormResponse(Dorm dorm, List<Member> members) {
    }

    public record MeResponse(User user, Dorm dorm, List<Member> members) {
    }

    public record AlarmsResponse(List<Alarm> alarms) {
    }

    public record ConfirmationsResponse(List<Confirmation> confirmations) {
    }

    public record OkResponse(boolean ok) {
    }
}
