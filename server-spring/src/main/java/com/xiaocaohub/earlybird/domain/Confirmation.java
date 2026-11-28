package com.xiaocaohub.earlybird.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** 连坐确认事件（追加式记录；客户端按「响铃会话时间戳」过滤拉取）。 */
@Entity
@Table(name = "confirmation", uniqueConstraints =
        @UniqueConstraint(name = "uk_confirmation_once", columnNames = {"dorm_id", "session_id", "user_id"}))
public class Confirmation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long pk;

    @Column(nullable = false)
    private String dormId;
    @Column(nullable = false)
    private String userId;
    private int round;
    @Column(name = "event_date", nullable = false, length = 10)
    private String date;
    private long confirmedAt;

    /**
     * 响铃会话号 = 该次叫醒事件的 triggeredAt。
     * 客户端按会话号精确匹配合并确认，防止上一轮的确认泄漏进新一回合
     * （旧记录为 0，永不匹配，天然安全）。
     */
    private long sessionId;

    protected Confirmation() {
    }

    public Confirmation(String dormId, String userId, int round, String date,
                        long sessionId, long confirmedAt) {
        this.dormId = dormId;
        this.userId = userId;
        this.round = round;
        this.date = date;
        this.sessionId = sessionId;
        this.confirmedAt = confirmedAt;
    }

    public Long getPk() { return pk; }
    public String getDormId() { return dormId; }
    public String getUserId() { return userId; }
    public int getRound() { return round; }
    public String getDate() { return date; }
    public long getSessionId() { return sessionId; }
    public long getConfirmedAt() { return confirmedAt; }
}
