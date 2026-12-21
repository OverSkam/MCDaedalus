package overskam.projectM.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import overskam.projectM.common.model.AbstractModel;

/**
 * A message that still has to reach the broker. The row is removed once the broker confirms it.
 */
@Data
@Entity
@EqualsAndHashCode(callSuper = true)
@Table(name = "outbox_messages")
public class OutboxMessage extends AbstractModel {
    @Column(name = "exchange", nullable = false)
    private String exchange;
    
    @Column(name = "routing_key", nullable = false)
    private String routingKey;
    
    @Column(name = "payload", nullable = false, columnDefinition = "text")
    private String payload;
}
