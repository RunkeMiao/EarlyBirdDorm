package com.xiaocaohub.earlybird.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Column;
import jakarta.persistence.UniqueConstraint;

/** 账号。passwordHash 为客户端摘要（演示级）；上 HTTPS 后应改服务端加盐哈希。 */
@Entity
@Table(name = "app_user", uniqueConstraints = @UniqueConstraint(columnNames = "username"))
public class AppUser {
    @Id
    private String id;
    @Column(nullable = false, unique = true, length = 20)
    private String username;
    @Column(nullable = false, length = 20)
    private String nickname;
    @Column(nullable = false)
    private String passwordHash;
    private long createdAt;

    protected AppUser() {
    }

    public AppUser(String id, String username, String nickname, String passwordHash, long createdAt) {
        this.id = id;
        this.username = username;
        this.nickname = nickname;
        this.passwordHash = passwordHash;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }
    public String getUsername() { return username; }
    public String getNickname() { return nickname; }
    public String getPasswordHash() { return passwordHash; }
    public long getCreatedAt() { return createdAt; }
}
