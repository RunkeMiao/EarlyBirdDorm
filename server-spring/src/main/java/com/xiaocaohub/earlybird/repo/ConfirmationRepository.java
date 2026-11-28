package com.xiaocaohub.earlybird.repo;

import com.xiaocaohub.earlybird.domain.Confirmation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ConfirmationRepository extends JpaRepository<Confirmation, Long> {
    List<Confirmation> findByDormId(String dormId);
    boolean existsByDormIdAndSessionIdAndUserId(String dormId, long sessionId, String userId);
    void deleteByConfirmedAtBefore(long cutoff);
    void deleteByDormId(String dormId);
}
