package com.xiaocaohub.earlybird.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 宿舍成员关系。userId 与客户端会话中的 userId 对应。 */
@Entity
@Table(name = "dorm_member")
public class DormMember {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long pk;

    @Column(nullable = false)
    private String dormId;
    @Column(nullable = false)
    private String userId;
    @Column(nullable = false, length = 20)
    private String nickname;
    private boolean isOwner;
    private long joinedAt;

    protected DormMember() {
    }

    public DormMember(String dormId, String userId, String nickname, boolean isOwner, long joinedAt) {
        this.dormId = dormId;
        this.userId = userId;
        this.nickname = nickname;
        this.isOwner = isOwner;
        this.joinedAt = joinedAt;
    }

    public Long getPk() { return pk; }
    public String getDormId() { return dormId; }
    public String getUserId() { return userId; }
    public String getNickname() { return nickname; }
    public boolean isOwner() { return isOwner; }
    public long getJoinedAt() { return joinedAt; }

    public void setOwner(boolean owner) { isOwner = owner; }
}
