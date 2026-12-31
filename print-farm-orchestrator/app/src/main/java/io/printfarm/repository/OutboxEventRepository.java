package io.printfarm.repository;

import io.printfarm.model.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    // Only the oldest pending event of each order can be claimed. All pods use the database clock.
    @Query(value = """
            select e.* from outbox_event e
            where e.destination = 'kafka' and e.delivery_state = 'PENDING' and e.sent_at is null
              and (e.lease_until is null or e.lease_until < current_timestamp)
              and not exists (select 1 from outbox_event p where p.aggregate_id = e.aggregate_id
                              and p.destination = 'kafka' and p.sent_at is null and p.seq < e.seq)
            order by e.seq limit 1 for update of e skip locked
            """, nativeQuery = true)
    Optional<OutboxEvent> claimNext();

    @Query(value = """
            select * from outbox_event
            where destination <> 'kafka' and delivery_state = 'PENDING' and next_attempt_at <= current_timestamp
              and (lease_until is null or lease_until < current_timestamp)
            order by next_attempt_at, seq limit 1 for update skip locked
            """, nativeQuery = true)
    Optional<OutboxEvent> claimPartner();

    @Modifying
    @Query(value = """
            update outbox_event set owner = :token, lease_until = current_timestamp + interval '30 seconds'
            where id = :id
            """, nativeQuery = true)
    void lease(UUID id, UUID token);

    @Transactional
    @Modifying
    @Query(value = """
            update outbox_event set sent_at = current_timestamp, owner = null, lease_until = null,
                delivery_state = 'SENT', next_attempt_at = null,
                replay_count = replay_count + case when destination <> 'kafka' then 1 else 0 end
            where id = :id and owner = :token
            """, nativeQuery = true)
    int acknowledge(UUID id, UUID token);

    @Transactional
    @Modifying
    @Query(value = """
            update outbox_event set owner = null, lease_until = null, replay_count = replay_count + 1,
                delivery_state = :state, last_error = :reason,
                next_attempt_at = case when :state = 'PENDING'
                    then current_timestamp + :waitSeconds * interval '1 second' end
            where id = :id and owner = :token
            """, nativeQuery = true)
    int defer(UUID id,
              UUID token,
              String state,
              String reason,
              long waitSeconds);
}
