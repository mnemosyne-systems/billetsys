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
import ai.mnemosyne_systems.service.DirectoryService;
import ai.mnemosyne_systems.util.AuthHelper;
import ai.mnemosyne_systems.util.CurrentUser;
import io.quarkus.elytron.security.common.BcryptUtil;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.List;
import java.util.UUID;

@Path("/api/{role}/externals")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({ "support", "tam", "superuser", "user" })
public class ExternalUserApiResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    DirectoryService directoryService;

    @GET
    @Transactional
    public UserDirectoryApiModels.DirectoryListResponse list(@PathParam("role") String role,
            @QueryParam("companyId") Long companyId) {
        User actor = requireRole(currentUser.get(), role);
        Long resolvedCompanyId = resolveCompanyIdForRole(actor, role, companyId);

        List<UserDirectoryApiModels.UserReference> users = resolvedCompanyId == null ? List.of()
                : directoryService.userEntriesForCompany(resolvedCompanyId).stream()
                        .filter(entry -> User.TYPE_EXTERNAL.equalsIgnoreCase(entry.type()))
                        .map(entry -> new UserDirectoryApiModels.UserReference(entry.id(), entry.username(),
                                entry.displayName(), entry.email(), entry.type(),
                                UserDirectoryApiModels.typeLabel(entry.type()), "/" + role + "/externals/" + entry.id(),
                                null, entry.active()))
                        .toList();

        String createPath = "/" + role + "/externals/new";
        Company company = resolvedCompanyId == null ? null : Company.findById(resolvedCompanyId);
        return new UserDirectoryApiModels.DirectoryListResponse("External Contributors", "", resolvedCompanyId, false,
                true, createPath, company == null ? List.of() : List.of(UserDirectoryApiModels.companyOption(company)),
                users);
    }

    @GET
    @Path("/bootstrap")
    @Transactional
    public UserDirectoryApiModels.UserFormResponse bootstrap(@PathParam("role") String role,
            @QueryParam("userId") Long userId, @QueryParam("companyId") Long companyId,
            @QueryParam("countryId") Long countryId) {
        User actor = requireRole(currentUser.get(), role);
        User user;
        Long resolvedCompanyId;
        if (userId != null) {
            CompanyExternalUser target = requireAccessibleExternalUser(actor, role, userId);
            user = target.user();
            resolvedCompanyId = target.company().id;
        } else {
            resolvedCompanyId = resolveCompanyIdForRole(actor, role, companyId);
            if (resolvedCompanyId == null && !("support".equals(role) && companyId == null)) {
                throw new NotFoundException();
            }
            user = new User();
            user.type = User.TYPE_EXTERNAL;
        }

        List<DirectoryService.CompanyOption> availableCompanies;
        if ("support".equals(role)) {
            availableCompanies = Company.<Company> list("order by name").stream()
                    .map(company -> new DirectoryService.CompanyOption(company.id, company.name)).toList();
        } else {
            availableCompanies = directoryService.companyOptionsForActor(actor.id);
        }

        Country selectedCountry = selectCountry(user, countryId);
        if (user.country == null) {
            user.country = selectedCountry;
        }
        if (user.timezone == null && selectedCountry != null) {
            user.timezone = Timezone.find("country = ?1 and name = ?2", selectedCountry, "America/New_York")
                    .firstResult();
        }

        List<Country> countries = Country.list("order by name");
        List<Timezone> timezones = selectedCountry == null ? List.of()
                : Timezone.list("country = ?1 order by name", selectedCountry);

        String submitPath = userId == null ? "/" + role + "/externals" : "/" + role + "/externals/" + userId;
        String title = userId == null ? "External Contributor" : "Edit External Contributor";

        List<UserDirectoryApiModels.CompanyOption> companyOptions = availableCompanies.stream()
                .map(option -> new UserDirectoryApiModels.CompanyOption(option.id(), option.name())).toList();
        if ("support".equals(role)) {
            java.util.ArrayList<UserDirectoryApiModels.CompanyOption> withUnassigned = new java.util.ArrayList<>();
            withUnassigned.add(new UserDirectoryApiModels.CompanyOption(0L, "Unassigned"));
            withUnassigned.addAll(companyOptions);
            companyOptions = withUnassigned;
        }
        return new UserDirectoryApiModels.UserFormResponse(title, submitPath, "/" + role + "/externals",
                resolvedCompanyId, true, false, companyOptions,
                countries.stream().map(UserDirectoryApiModels::countryOption).toList(),
                timezones.stream().map(UserDirectoryApiModels::timezoneOption).toList(),
                List.of(new UserDirectoryApiModels.TypeOption(User.TYPE_EXTERNAL, "External")),
                UserDirectoryApiModels.userFormData(user, resolvedCompanyId));
    }

    @GET
    @Path("/{id}")
    @Transactional
    public UserDirectoryApiModels.UserDetailResponse detail(@PathParam("role") String role, @PathParam("id") Long id) {
        User actor = requireRole(currentUser.get(), role);
        CompanyExternalUser target = requireAccessibleExternalUser(actor, role, id);
        User user = target.user();
        Company userCompany = target.company();

        return new UserDirectoryApiModels.UserDetailResponse(user.id, user.name, user.getDisplayName(), user.fullName,
                user.email, user.social, user.phoneNumber, user.phoneExtension, user.type, "External",
                user.country == null ? null : user.country.name, user.timezone == null ? null : user.timezone.name,
                user.logoBase64, userCompany.id, userCompany.name, null, "/" + role + "/externals/" + user.id + "/edit",
                "/" + role + "/externals/" + user.id + "/delete", "/" + role + "/externals", user.active);
    }

    private CompanyExternalUser requireAccessibleExternalUser(User actor, String role, Long id) {
        User user = User.findById(id);
        if (user == null || !User.TYPE_EXTERNAL.equals(user.type)) {
            throw new NotFoundException();
        }
        Company userCompany = Company.<Company> find("select c from Company c join c.users u where u = ?1", user)
                .firstResult();
        Long roleCompanyId = resolveCompanyIdForRole(actor, role, userCompany == null ? null : userCompany.id);
        if (userCompany == null || roleCompanyId == null || !userCompany.id.equals(roleCompanyId)) {
            throw new NotFoundException();
        }
        return new CompanyExternalUser(user, userCompany);
    }

    private record CompanyExternalUser(User user, Company company) {
    }

    private User requireRole(User user, String role) {
        if (user == null) {
            throw new NotAuthorizedException(Response.status(Response.Status.UNAUTHORIZED).build());
        }
        if ("support".equals(role) && AuthHelper.isSupport(user))
            return user;
        if ("tam".equals(role) && AuthHelper.isTam(user))
            return user;
        if ("superuser".equals(role) && AuthHelper.isSuperuser(user))
            return user;
        if ("user".equals(role) && AuthHelper.isUser(user))
            return user;

        throw new NotAuthorizedException(Response.status(Response.Status.UNAUTHORIZED).build());
    }

    private Long resolveCompanyIdForRole(User user, String role, Long requestedCompanyId) {
        if ("support".equals(role)) {
            if (requestedCompanyId != null) {
                Company company = Company.findById(requestedCompanyId);
                return company == null ? null : company.id;
            }
            return null; // Prompt for selection or default
        }
        if ("tam".equals(role) || "superuser".equals(role) || "user".equals(role)) {
            List<DirectoryService.CompanyOption> companies = directoryService.companyOptionsForActor(user.id);
            if (companies.isEmpty()) {
                return null;
            }
            if (requestedCompanyId != null) {
                return companies.stream()
                        .filter(option -> option.id() != null && option.id().equals(requestedCompanyId)).findFirst()
                        .orElse(companies.get(0)).id();
            }
            return companies.get(0).id();
        }
        return null;
    }

    private Country selectCountry(User user, Long countryId) {
        if (countryId != null) {
            Country country = Country.findById(countryId);
            if (country != null) {
                return country;
            }
        }
        if (user != null && user.country != null) {
            return user.country;
        }
        return Country.find("code", "US").firstResult();
    }
}
