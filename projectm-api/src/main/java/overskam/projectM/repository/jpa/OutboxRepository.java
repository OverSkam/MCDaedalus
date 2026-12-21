package overskam.projectM.repository.jpa;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import overskam.projectM.model.OutboxMessage;

import java.util.List;
import java.util.UUID;

public interface OutboxRepository extends JpaRepository<OutboxMessage, UUID> {
    /**
     * Locked rows are skipped, so several API instances can relay side by side.
     */
    @Query(value = """
        SELECT * FROM outbox_messages
        ORDER BY create_date, id
        LIMIT 50
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<OutboxMessage> lockOldest();
}
