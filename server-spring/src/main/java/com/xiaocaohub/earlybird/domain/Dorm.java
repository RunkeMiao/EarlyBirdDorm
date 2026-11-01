package com.xiaocaohub.earlybird.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 宿舍（房间）。inviteCode 为 6 位邀请码（去混淆字符集）。 */
@Entity
@Table(name = "dorm")
public class Dorm {
    @Id
    private String id;
    @Column(nullable = false, length = 30)
    private String name;
    @Column(nullable = false, unique = true, length = 6)
    private String inviteCode;
    @Column(nullable = false)
    private String ownerId;
    private long createdAt;

    protected Dorm() {
    }

    public Dorm(String id, String name, String inviteCode, String ownerId, long createdAt) {
        this.id = id;
        this.name = name;
        this.inviteCode = inviteCode;
        this.ownerId = ownerId;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getInviteCode() { return inviteCode; }
    public String getOwnerId() { return ownerId; }
    public long getCreatedAt() { return createdAt; }

    public void setOwnerId(String ownerId) { this.ownerId = ownerId; }
}
