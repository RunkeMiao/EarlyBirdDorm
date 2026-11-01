package com.xiaocaohub.earlybird.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 宿舍共享闹钟（整表镜像同步，各端本地注册系统闹钟）。 */
@Entity
@Table(name = "alarm_record")
public class AlarmRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long pk;

    @Column(nullable = false)
    private String dormId;
    @Column(nullable = false, length = 5)
    private String time;
    @Column(nullable = false, length = 20)
    private String repeatDaysCsv;
    private boolean enabled;
    @Column(length = 30)
    private String label;
    private boolean groupAlarm;

    protected AlarmRecord() {
    }

    public AlarmRecord(String dormId, String time, String repeatDaysCsv,
                       boolean enabled, String label, boolean groupAlarm) {
        this.dormId = dormId;
        this.time = time;
        this.repeatDaysCsv = repeatDaysCsv;
        this.enabled = enabled;
        this.label = label;
        this.groupAlarm = groupAlarm;
    }

    public Long getPk() { return pk; }
    public String getDormId() { return dormId; }
    public String getTime() { return time; }
    public String getRepeatDaysCsv() { return repeatDaysCsv; }
    public boolean isEnabled() { return enabled; }
    public String getLabel() { return label; }
    public boolean isGroupAlarm() { return groupAlarm; }
}
