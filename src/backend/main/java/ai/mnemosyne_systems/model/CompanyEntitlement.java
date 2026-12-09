/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.model;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "company_entitlements")
public class CompanyEntitlement extends PanacheEntityBase {
    public static final int DURATION_MONTHLY = 1;
    public static final int DURATION_YEARLY = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    public Company company;

    @ManyToOne(optional = false)
    @JoinColumn(name = "entitlement_id", nullable = false)
    public Entitlement entitlement;

    @ManyToOne(optional = false)
    @JoinColumn(name = "support_level_id", nullable = false)
    public Level supportLevel;

    public LocalDate date;

    public Integer duration;
}
