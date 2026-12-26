/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.model;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

@Entity
@Table(name = "users", uniqueConstraints = @UniqueConstraint(name = "uk_users_email", columnNames = "email"))
public class User extends PanacheEntityBase {

    public static final String TYPE_SUPPORT = "support";
    public static final String TYPE_ADMIN = "admin";
    public static final String TYPE_USER = "user";
    public static final String TYPE_TAM = "tam";
    public static final String TYPE_SUPERUSER = "superuser";
    public static final String TYPE_EXTERNAL = "external";
    public static final String TYPE_PARTICIPANT = "participant";

    public static final int MIN_SUPPORT_TIER = 1;
    public static final int MAX_SUPPORT_TIER = 3;

    public static final String DISABLED_PASSWORD_HASH = "$2a$10$DISABLEDACCOUNTDISABLEDACCOUNTDISABLEDACCOUNTDISABLED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "keycloak_id", unique = true, nullable = true)
    public String keycloakId;

    @Column(nullable = false)
    public String name;

    @Column(name = "full_name")
    public String fullName;

    @Column(nullable = false)
    public String email;

    @Column
    public String social;

    @Column(name = "phone_number")
    public String phoneNumber;

    @Column(name = "phone_extension")
    public String phoneExtension;

    @ManyToOne
    @JoinColumn(name = "timezone_id")
    public Timezone timezone;

    @ManyToOne
    @JoinColumn(name = "country_id")
    public Country country;

    @Column(name = "user_type", nullable = false)
    public String type;

    @Column(name = "password_hash")
    public String passwordHash;

    @Column(name = "logo_base64", columnDefinition = "text")
    public String logoBase64;

    @Column(name = "email_format")
    public String emailFormat;

    @Column(name = "page_size")
    public Integer pageSize;

    @Column(name = "message_sort_direction")
    public String messageSortDirection;

    @Column(name = "active", nullable = false, columnDefinition = "boolean default true")
    public boolean active = true;

    @ElementCollection
    @CollectionTable(name = "user_support_tiers", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "tier", nullable = false)
    public Set<Integer> supportTiers = new HashSet<>();

    /** Support people without any tier work at the first one. */
    public boolean hasSupportTier(int tier) {
        return supportTiers.isEmpty() ? tier == MIN_SUPPORT_TIER : supportTiers.contains(tier);
    }

    public static boolean usernameExists(String username) {
        if (username == null || username.isBlank()) {
            return false;
        }
        return count("lower(name) = ?1", username.trim().toLowerCase(Locale.ROOT)) > 0;
    }

    /**
     * Returns the formatted phone number with extension if available.
     */
    public String getFormattedPhone() {
        if (phoneNumber == null || phoneNumber.isBlank()) {
            return null;
        }
        if (phoneExtension != null && !phoneExtension.isBlank()) {
            return phoneNumber + " ext. " + phoneExtension;
        }
        return phoneNumber;
    }

    /**
     * Returns the display name (full name if available, otherwise username).
     */
    public String getDisplayName() {
        if (fullName != null && !fullName.isBlank()) {
            return fullName;
        }
        return name;
    }
}
