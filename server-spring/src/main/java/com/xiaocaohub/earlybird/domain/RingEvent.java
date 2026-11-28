package com.xiaocaohub.earlybird.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 「叫醒事件」：一端发起响铃（如开始叫醒测试或真实到点）时记录，
 * 同宿舍其他端轮询/SSE 获取后本地拉响，实现全宿舍同步响铃。
 * 只保留最近一条（替换式），按 triggeredAt 判重。
 */
@Entity
@Table(name = "ring_event")
public class RingEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long pk;

    @Column(nullable = false)
    private String dormId;

    private int round;

    @Column(name = "event_date", nullable = false, length = 10)
    private String date;

    /**
     * 事件来源标识。真实闹钟路径为 "alarm:&lt;闹钟id&gt;:&lt;HH:mm&gt;"——
     * 两台手机的本地闹钟几乎同时触发时，服务端按同源+30 秒窗口合并为
     * 同一事件（共享会话号）；演示路径为 null，每次开始都新建事件。
     */
    @Column(length = 40)
    private String source;

    private long triggeredAt;

    protected RingEvent() {
    }

    public RingEvent(String dormId, int round, String date, String source, long triggeredAt) {
        this.dormId = dormId;
        this.round = round;
        this.date = date;
        this.source = source;
        this.triggeredAt = triggeredAt;
    }

    public Long getPk() { return pk; }
    public String getDormId() { return dormId; }
    public int getRound() { return round; }
    public String getDate() { return date; }
    public String getSource() { return source; }
    public long getTriggeredAt() { return triggeredAt; }
}
