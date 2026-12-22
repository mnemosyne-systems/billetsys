/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.Country;
import ai.mnemosyne_systems.model.Timezone;
import ai.mnemosyne_systems.model.User;
import io.quarkus.runtime.annotations.RegisterForReflection;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class UserDirectoryApiModels {

    private UserDirectoryApiModels() {
    }

    @RegisterForReflection
    public record CompanyOption(Long id, String name) {
    }

    @RegisterForReflection
    public record CountryOption(Long id, String name, String code) {
    }

    @RegisterForReflection
    public record TimezoneOption(Long id, String name) {
    }

    @RegisterForReflection
    public record TypeOption(String value, String label) {
    }

    @RegisterForReflection
    public record UserReference(Long id, String username, String displayName, String email, String type,
            String typeLabel, String detailPath, String editPath, boolean active) {
    }

    @RegisterForReflection
    public record DirectoryListResponse(String title, String description, Long selectedCompanyId,
            boolean showCompanySelector, boolean companyLocked, String createPath, List<CompanyOption> companies,
            List<UserReference> items) {
    }

    @RegisterForReflection
    public record UserFormData(Long id, String name, String fullName, String email, String social, String phoneNumber,
            String phoneExtension, Long countryId, Long timezoneId, String type, Long companyId, Boolean active) {
    }

    @RegisterForReflection
    public record UserFormResponse(String title, String submitPath, String cancelPath, Long selectedCompanyId,
            boolean companyLocked, boolean passwordRequired, List<CompanyOption> companies,
            List<CountryOption> countries, List<TimezoneOption> timezones, List<TypeOption> types, UserFormData user) {
    }

    @RegisterForReflection
    public record UserDetailResponse(Long id, String username, String displayName, String fullName, String email,
            String social, String phoneNumber, String phoneExtension, String type, String typeLabel, String countryName,
            String timezoneName, String logoBase64, Long companyId, String companyName, String companyPath,
            String editPath, String deletePath, String backPath, boolean active) {
    }

    @RegisterForReflection
    public record CompanyDetailResponse(Long id, String name, String address1, String address2, String city,
            String state, String zip, String phoneNumber, String countryName, String timezoneName,
            List<UserReference> users, List<UserReference> superusers, List<UserReference> tamUsers,
            List<UserReference> supportUsers, String backPath) {
    }

    public static CompanyOption companyOption(Company company) {
        return new CompanyOption(company == null ? null : company.id, company == null ? null : company.name);
    }

    public static List<CompanyOption> prependUnassignedCompanyOption(List<Company> companies) {
        List<CompanyOption> options = new ArrayList<>();
        options.add(new CompanyOption(0L, "Unassigned"));
        if (companies != null) {
            options.addAll(companies.stream().map(UserDirectoryApiModels::companyOption).toList());
        }
        return options;
    }

    public static CountryOption countryOption(Country country) {
        return new CountryOption(country == null ? null : country.id, country == null ? null : country.name,
                country == null ? null : country.code);
    }

    public static TimezoneOption timezoneOption(Timezone timezone) {
        return new TimezoneOption(timezone == null ? null : timezone.id, timezone == null ? null : timezone.name);
    }

    public static UserReference userReference(User user, String detailPath, String editPath) {
        return new UserReference(user == null ? null : user.id, user == null ? null : user.name,
                user == null ? null : user.getDisplayName(), user == null ? null : user.email,
                user == null ? null : user.type, typeLabel(user == null ? null : user.type), detailPath, editPath,
                user != null && user.active);
    }

    public static UserFormData userFormData(User user, Long companyId) {
        return new UserFormData(user == null ? null : user.id, user == null ? null : user.name,
                user == null ? null : user.fullName, user == null ? null : user.email,
                user == null ? null : user.social, user == null ? null : user.phoneNumber,
                user == null ? null : user.phoneExtension,
                user == null || user.country == null ? null : user.country.id,
                user == null || user.timezone == null ? null : user.timezone.id, user == null ? null : user.type,
                companyId, user == null ? null : user.active);
    }

    public static String typeLabel(String type) {
        if (type == null) {
            return "User";
        }
        return switch (type.trim().toLowerCase(Locale.ENGLISH)) {
            case User.TYPE_ADMIN -> "Admin";
            case User.TYPE_SUPPORT -> "Support";
            case User.TYPE_TAM -> "TAM";
            case User.TYPE_SUPERUSER -> "Superuser";
            case User.TYPE_EXTERNAL -> "External";
            default -> "User";
        };
    }

    @RegisterForReflection
    public record UserSuggestionResponse(List<UserSuggestion> items) {
    }

    @RegisterForReflection
    public record UserSuggestion(Long id, String name, String title, String detailPath) {
    }
}
