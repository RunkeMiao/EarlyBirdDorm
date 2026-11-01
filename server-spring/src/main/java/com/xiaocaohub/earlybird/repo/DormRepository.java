package com.xiaocaohub.earlybird.repo;

import com.xiaocaohub.earlybird.domain.Dorm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DormRepository extends JpaRepository<Dorm, String> {
    Optional<Dorm> findByInviteCode(String inviteCode);
}
