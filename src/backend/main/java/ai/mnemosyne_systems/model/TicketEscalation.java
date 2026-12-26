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
import java.time.LocalDateTime;

/** One move of a ticket between support tiers. The user ids are loose keys, so history survives user deletion. */
@Entity
@Table(name = "ticket_escalations", indexes = {
        @Index(name = "idx_ticket_escalations_ticket_id", columnList = "ticket_id") })
public class TicketEscalation extends PanacheEntityBase {

    /** Target of an escalation from the highest tier. The ticket itself stays at that tier. */
    public static final int ENGINEERING = User.MAX_SUPPORT_TIER + 1;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    public Ticket ticket;

    @Column(name = "from_tier", nullable = false)
    public int fromTier;

    @Column(name = "to_tier", nullable = false)
    public int toTier;

    @Column(name = "from_user_id")
    public Long fromUserId;

    @Column(name = "to_user_id")
    public Long toUserId;

    @Column(name = "actor_id")
    public Long actorId;

    @Column(name = "automatic", nullable = false)
    public boolean automatic;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt;
}
