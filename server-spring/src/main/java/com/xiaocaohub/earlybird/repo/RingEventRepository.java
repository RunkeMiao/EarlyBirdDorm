package com.xiaocaohub.earlybird.repo;

import com.xiaocaohub.earlybird.domain.RingEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RingEventRepository extends JpaRepository<RingEvent, Long> {
    Optional<RingEvent> findTopByDormIdOrderByTriggeredAtDesc(String dormId);
    void deleteByDormId(String dormId);
}
