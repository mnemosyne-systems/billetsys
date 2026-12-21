/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.model;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "tickets")
public class Ticket extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public String name;

    @Column
    public String title;

    @Column(nullable = false)
    public String status;

    @ManyToOne
    @JoinColumn(name = "category_id")
    public Category category;

    @Column(name = "external_issue_link")
    public String externalIssueLink;

    @ManyToOne(optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    public Company company;

    @ManyToOne
    @JoinColumn(name = "requester_id")
    public User requester;

    @ManyToOne
    @JoinColumn(name = "company_entitlement_id")
    public CompanyEntitlement companyEntitlement;

    @ManyToOne
    @JoinColumn(name = "affects_version_id")
    public Version affectsVersion;

    @ManyToOne
    @JoinColumn(name = "resolved_version_id")
    public Version resolvedVersion;

    @Column
    public Integer rating;

    @Column(name = "rating_comment", length = 2000)
    public String ratingComment;

    @Column(name = "resolved_at")
    public java.time.LocalDateTime resolvedAt;

    /** Support tier that handles the ticket, not its service level. Null on tickets from before tiers existed. */
    @Column(name = "support_tier")
    public Integer supportTier;

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL, orphanRemoval = true)
    public List<Message> messages = new ArrayList<>();

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL, orphanRemoval = true)
    public List<TicketCustomFieldValue> customFieldValues = new ArrayList<>();

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL, orphanRemoval = true)
    public List<TicketStackTrace> stackTraces = new ArrayList<>();

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL, orphanRemoval = true)
    public List<TicketEscalation> escalations = new ArrayList<>();

    @ManyToMany
    @JoinTable(name = "ticket_supports", joinColumns = @JoinColumn(name = "ticket_id"), inverseJoinColumns = @JoinColumn(name = "user_id"))
    public List<User> supportUsers = new ArrayList<>();

    @ManyToMany
    @JoinTable(name = "ticket_tams", joinColumns = @JoinColumn(name = "ticket_id"), inverseJoinColumns = @JoinColumn(name = "user_id"))
    public List<User> tamUsers = new ArrayList<>();

    @ManyToMany
    @JoinTable(name = "ticket_externals", joinColumns = @JoinColumn(name = "ticket_id"), inverseJoinColumns = @JoinColumn(name = "user_id"))
    public List<User> externalUsers = new ArrayList<>();

    @ManyToMany
    @JoinTable(name = "ticket_participants", joinColumns = @JoinColumn(name = "ticket_id"), inverseJoinColumns = @JoinColumn(name = "user_id"))
    public List<User> userUsers = new ArrayList<>();

    public static String formatName(Company company, long sequence) {
        String base = company == null || company.name == null ? "" : company.name.trim();
        base = base.replaceAll("\\s+", "");
        if (base.isBlank()) {
            base = "COMP";
        }
        if (base.length() > 6) {
            base = base.substring(0, 6);
        }
        return base + "-" + String.format("%05d", sequence);
    }

    public static String previewNextName(Company company) {
        long current = currentSequence(company);
        return formatName(company, current + 1);
    }

    public static String nextName(Company company) {
        long current = currentSequence(company);
        long next = current + 1;
        if (company != null) {
            company.ticketSequence = next;
        }
        return formatName(company, next);
    }

    private static long currentSequence(Company company) {
        if (company == null) {
            return 0;
        }
        if (company.ticketSequence != null) {
            return company.ticketSequence;
        }
        return Ticket.count("company", company);
    }

    public static String normalizeTitle(String title) {
        if (title == null) {
            return null;
        }
        String normalized = title.trim().replaceAll("\\s+", " ");
        return normalized.isBlank() ? null : normalized;
    }

    public int currentSupportTier() {
        return supportTier == null ? User.MIN_SUPPORT_TIER : supportTier;
    }

    public String displayTitle() {
        String normalized = normalizeTitle(title);
        return normalized != null ? normalized : name;
    }
}
