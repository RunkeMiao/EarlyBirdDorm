CREATE TABLE app_user (
    id VARCHAR(255) NOT NULL PRIMARY KEY,
    username VARCHAR(20) NOT NULL,
    nickname VARCHAR(20) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at BIGINT NOT NULL,
    CONSTRAINT uk_app_user_username UNIQUE (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE dorm (
    id VARCHAR(255) NOT NULL PRIMARY KEY,
    name VARCHAR(30) NOT NULL,
    invite_code VARCHAR(6) NOT NULL,
    owner_id VARCHAR(255) NOT NULL,
    created_at BIGINT NOT NULL,
    CONSTRAINT uk_dorm_invite_code UNIQUE (invite_code),
    INDEX ix_dorm_owner (owner_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE dorm_member (
    pk BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    dorm_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    nickname VARCHAR(20) NOT NULL,
    is_owner BIT(1) NOT NULL,
    joined_at BIGINT NOT NULL,
    CONSTRAINT uk_dorm_member UNIQUE (dorm_id, user_id),
    INDEX ix_dorm_member_user (user_id),
    INDEX ix_dorm_member_order (dorm_id, joined_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE alarm_record (
    pk BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    uuid VARCHAR(255) NOT NULL,
    dorm_id VARCHAR(255) NOT NULL,
    alarm_time VARCHAR(5) NOT NULL,
    repeat_days_csv VARCHAR(20) NOT NULL,
    enabled BIT(1) NOT NULL,
    label VARCHAR(30),
    group_alarm BIT(1) NOT NULL,
    CONSTRAINT uk_alarm_record_uuid UNIQUE (uuid),
    INDEX ix_alarm_record_dorm (dorm_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE confirmation (
    pk BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    dorm_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    round INT NOT NULL,
    event_date VARCHAR(10) NOT NULL,
    confirmed_at BIGINT NOT NULL,
    session_id BIGINT NOT NULL,
    CONSTRAINT uk_confirmation_once UNIQUE (dorm_id, session_id, user_id),
    INDEX ix_confirmation_dorm (dorm_id),
    INDEX ix_confirmation_time (confirmed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ring_event (
    pk BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    dorm_id VARCHAR(255) NOT NULL,
    round INT NOT NULL,
    event_date VARCHAR(10) NOT NULL,
    source VARCHAR(40),
    triggered_at BIGINT NOT NULL,
    INDEX ix_ring_event_latest (dorm_id, triggered_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
