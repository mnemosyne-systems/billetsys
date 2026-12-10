/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.model;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;

@Entity
@Table(name = "ticket_stack_traces", uniqueConstraints = @UniqueConstraint(name = "uk_ticket_stack_trace", columnNames = {
        "ticket_id", "fingerprint" }), indexes = {
                @Index(name = "idx_ticket_stack_trace_fingerprint", columnList = "fingerprint") })
public class TicketStackTrace extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    public Ticket ticket;

    @Column(name = "message_id")
    public Long messageId;

    @Column(nullable = false, length = 64)
    public String fingerprint;

    @Column(name = "stack_trace", nullable = false, columnDefinition = "text")
    public String stackTrace;

    @Column(name = "occurrence_count", nullable = false)
    public int occurrenceCount = 1;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt;

    @Column(name = "last_seen_at", nullable = false)
    public LocalDateTime lastSeenAt;
}
