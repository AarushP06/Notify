package com.notify.account;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.notify.account.IdentityProviderGateway.EmailAlreadyUsedException;
import com.notify.account.IdentityProviderGateway.IdentityProviderUnavailableException;
import com.notify.account.UserAccount.Permission;
import com.notify.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Instant;
import java.util.Set;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NTF-3 (US-01.6) acceptance criteria against a real PostgreSQL database. Auth0 is replaced by a
 * mock {@link IdentityProviderGateway}; requests carry a bearer token that the mock {@link JwtDecoder}
 * turns into an Auth0 JWT, so the real security rules and role mapping apply.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AccountManagementTests {
    @Test
    void workloadListsOnlyActiveEmployees() throws Exception {
        var now = Instant.parse("2026-12-14T00:00:00Z");
        var active = new UserAccount(UUID.randomUUID(), "auth0|workload-active", "Active Employee",
                "active-workload@example.com", Role.EMPLOYEE, UserAccount.Language.EN, Set.of(), now);
        var inactive = new UserAccount(UUID.randomUUID(), "auth0|workload-inactive", "Inactive Employee",
                "inactive-workload@example.com", Role.EMPLOYEE, UserAccount.Language.EN, Set.of(), now);
        ReflectionTestUtils.setField(inactive, "active", false);
        var manager = new UserAccount(UUID.randomUUID(), "auth0|workload-manager", "Team Manager",
                "manager-workload@example.com", Role.MANAGER, UserAccount.Language.EN, Set.of(), now);
        accounts.saveAll(List.of(active, inactive, manager));

        mockMvc.perform(get("/api/workload").with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employees.length()").value(1))
                .andExpect(jsonPath("$.employees[0].id").value(active.getId().toString()))
                .andExpect(jsonPath("$.employees[0].fullName").value("Active Employee"));
    }


    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final String MANAGER = "auth0|manager-luc";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private ActivityEntryRepository activity;

    @MockitoBean
    private IdentityProviderGateway identityProvider;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private RequestPostProcessor signedInAs(String subject, String... roles) {
        // Random per call, like ClientRegistrationTests: no credential-like literals in the repository.
        String token = UUID.randomUUID().toString();
        var jwt = Jwt.withTokenValue(token).header("alg", "RS256").subject(subject);
        if (roles.length > 0) jwt.claim("https://notify.local/roles", List.of(roles));
        when(jwtDecoder.decode(token)).thenReturn(jwt.build());
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            return request;
        };
    }

    private RequestPostProcessor manager() {
        return signedInAs(MANAGER, "MANAGER");
    }

    @BeforeEach
    void empty() {
        activity.deleteAll();
        accounts.deleteAll();
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post("/api/accounts").with(manager())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String details(String fullName, String email, String role) {
        return """
                {"fullName": "%s", "email": "%s", "role": "%s", "language": "FR",
                 "permissions": ["CLOSE_CASES", "GENERATE_REPORTS"]}
                """.formatted(fullName, email, role);
    }

    private UUID createdId(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
    }

    // Scenario 1: Create an account

    @Test
    void managerCreatesAnAccountWithARoleAndTheChangeIsLogged() throws Exception {
        when(identityProvider.createUser("marie@sunlife.test", "Marie Dubois", Role.EMPLOYEE))
                .thenReturn("auth0|marie");

        var result = create(details("  Marie   Dubois ", " marie@sunlife.test ", "EMPLOYEE"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.fullName").value("Marie Dubois"))
                .andExpect(jsonPath("$.email").value("marie@sunlife.test"))
                .andExpect(jsonPath("$.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.language").value("FR"))
                .andExpect(jsonPath("$.permissions[0]").value("CLOSE_CASES"))
                .andExpect(jsonPath("$.permissions[1]").value("GENERATE_REPORTS"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        UUID id = createdId(result);

        // The account exists with that role.
        var saved = accounts.findById(id).orElseThrow();
        assertThat(saved.getRole()).isEqualTo(Role.EMPLOYEE);
        assertThat(saved.getAuthSubject()).isEqualTo("auth0|marie");
        assertThat(saved.getPermissions()).containsExactlyInAnyOrder(Permission.CLOSE_CASES, Permission.GENERATE_REPORTS);
        mockMvc.perform(get("/api/accounts").with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").value("marie@sunlife.test"))
                .andExpect(jsonPath("$[0].role").value("EMPLOYEE"));

        // And the change is logged, with who made it.
        var history = activity.findByUserAccountIdOrderByOccurredAtDescIdDesc(id);
        assertThat(history).singleElement().satisfies(entry -> {
            assertThat(entry.getAction()).isEqualTo(ActivityLogService.ACCOUNT_CREATED);
            assertThat(entry.getDetails()).contains("EMPLOYEE");
            assertThat(entry.getPerformedBy()).isEqualTo(MANAGER);
        });
        mockMvc.perform(get("/api/accounts/{id}/activity", id).with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("ACCOUNT_CREATED"))
                .andExpect(jsonPath("$[0].performedBy").value(MANAGER));
    }

    @Test
    void managerCanCreateAnotherManager() throws Exception {
        when(identityProvider.createUser(any(), any(), eq(Role.MANAGER))).thenReturn("auth0|new-manager");
        create(details("Luc Bergeron", "luc@sunlife.test", "MANAGER"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("MANAGER"));
    }

    @Test
    void emailIsStoredInLowercaseLikeAuth0() throws Exception {
        when(identityProvider.createUser("marie.dubois@sunlife.test", "Marie Dubois", Role.EMPLOYEE))
                .thenReturn("auth0|marie");

        UUID id = createdId(create(details("Marie Dubois", " Marie.Dubois@SunLife.TEST ", "EMPLOYEE"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("marie.dubois@sunlife.test")));
        assertThat(accounts.findById(id).orElseThrow().getEmail()).isEqualTo("marie.dubois@sunlife.test");

        // Editing does the same, so Notify and Auth0 keep the same address.
        mockMvc.perform(put("/api/accounts/{id}", id).with(manager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(details("Marie Dubois", "MARIE.DUBOIS@sunlife.test", "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("marie.dubois@sunlife.test"));
        verify(identityProvider).updateUser("auth0|marie", "marie.dubois@sunlife.test", "Marie Dubois", Role.EMPLOYEE);
    }

    // Scenario 2: Change a role

    @Test
    void changedRoleIsSavedSentToAuth0ForTheNextSignInAndLogged() throws Exception {
        when(identityProvider.createUser(any(), any(), any())).thenReturn("auth0|marie");
        UUID id = createdId(create(details("Marie Dubois", "marie@sunlife.test", "EMPLOYEE")));

        mockMvc.perform(put("/api/accounts/{id}", id).with(manager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(details("Marie Dubois", "marie@sunlife.test", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"));

        assertThat(accounts.findById(id).orElseThrow().getRole()).isEqualTo(Role.MANAGER);
        // Auth0 keeps the role for the token issued at the next sign-in.
        verify(identityProvider).updateUser("auth0|marie", "marie@sunlife.test", "Marie Dubois", Role.MANAGER);
        assertThat(activity.findByUserAccountIdOrderByOccurredAtDescIdDesc(id))
                .extracting(ActivityEntry::getAction)
                .contains(ActivityLogService.ROLE_CHANGED, ActivityLogService.ACCOUNT_CREATED);
    }

    @Test
    void newRoleAppliesAtTheNextSignIn() throws Exception {
        // Before: Marie's token says EMPLOYEE, so manager screens are closed.
        mockMvc.perform(get("/api/accounts").with(signedInAs("auth0|marie", "EMPLOYEE")))
                .andExpect(status().isForbidden());
        // After the change, Auth0 puts MANAGER in the token of her next sign-in.
        mockMvc.perform(get("/api/me").with(signedInAs("auth0|marie", "MANAGER")))
                .andExpect(jsonPath("$.role").value("MANAGER"));
        mockMvc.perform(get("/api/accounts").with(signedInAs("auth0|marie", "MANAGER")))
                .andExpect(status().isOk());
    }

    @Test
    void auth0FailureLeavesTheAccountUnchanged() throws Exception {
        when(identityProvider.createUser(any(), any(), any())).thenReturn("auth0|marie");
        UUID id = createdId(create(details("Marie Dubois", "marie@sunlife.test", "EMPLOYEE")));
        doThrow(new IdentityProviderUnavailableException("down", null))
                .when(identityProvider).updateUser(anyString(), anyString(), anyString(), any());

        mockMvc.perform(put("/api/accounts/{id}", id).with(manager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(details("Marie Dubois", "marie@sunlife.test", "MANAGER")))
                .andExpect(status().isServiceUnavailable());

        assertThat(accounts.findById(id).orElseThrow().getRole()).isEqualTo(Role.EMPLOYEE);
        assertThat(activity.findByUserAccountIdOrderByOccurredAtDescIdDesc(id)).hasSize(1);
    }

    @Test
    void editingAnUnknownAccountIsNotFound() throws Exception {
        mockMvc.perform(put("/api/accounts/{id}", UUID.randomUUID()).with(manager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(details("Nobody", "nobody@sunlife.test", "EMPLOYEE")))
                .andExpect(status().isNotFound());
    }

    // Scenario 3: Invalid or duplicate email

    @Test
    void invalidEmailCreatesNoAccountAndSaysWhatToCorrect() throws Exception {
        for (String email : List.of("not-an-email", "sam@sunlife", "sam @sunlife.test")) {
            create(details("Sam Roy", email, "EMPLOYEE"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors", aMapWithSize(1)))
                    .andExpect(jsonPath("$.fieldErrors.email").value("Enter a valid email, like name@sunlife.com."));
        }
        verify(identityProvider, never()).createUser(any(), any(), any());
        assertThat(accounts.count()).isZero();
        assertThat(activity.count()).isZero();
    }

    @Test
    void emailAlreadyUsedByAnotherAccountCreatesNoAccount() throws Exception {
        when(identityProvider.createUser(any(), any(), any())).thenReturn("auth0|marie");
        create(details("Marie Dubois", "marie@sunlife.test", "EMPLOYEE")).andExpect(status().isCreated());

        // Same email with other capitals is the same address.
        create(details("Marie Copy", "MARIE@SunLife.test", "MANAGER"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.fieldErrors.email").value("This email is already used by another account."));

        verify(identityProvider, never()).createUser(eq("MARIE@SunLife.test"), any(), any());
        assertThat(accounts.count()).isOne();
    }

    @Test
    void emailAlreadyUsedInAuth0CreatesNoAccount() throws Exception {
        when(identityProvider.createUser(any(), any(), any())).thenThrow(new EmailAlreadyUsedException());
        create(details("Sam Roy", "sam@sunlife.test", "EMPLOYEE"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.fieldErrors.email").value("This email is already used by another account."));
        assertThat(accounts.count()).isZero();
    }

    @Test
    void editCannotTakeTheEmailOfAnotherAccount() throws Exception {
        when(identityProvider.createUser(any(), any(), any())).thenReturn("auth0|marie", "auth0|luc");
        create(details("Marie Dubois", "marie@sunlife.test", "EMPLOYEE"));
        UUID luc = createdId(create(details("Luc Bergeron", "luc@sunlife.test", "EMPLOYEE")));

        mockMvc.perform(put("/api/accounts/{id}", luc).with(manager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(details("Luc Bergeron", "marie@sunlife.test", "EMPLOYEE")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.fieldErrors.email").exists());
        assertThat(accounts.findById(luc).orElseThrow().getEmail()).isEqualTo("luc@sunlife.test");
    }

    @Test
    void missingDetailsListEachFieldToCorrect() throws Exception {
        create("""
                {"fullName": "  ", "email": "", "role": null, "language": null}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", aMapWithSize(4)))
                .andExpect(jsonPath("$.fieldErrors.fullName").value("Enter the full name."))
                .andExpect(jsonPath("$.fieldErrors.email").value("Enter the work email."))
                .andExpect(jsonPath("$.fieldErrors.role").value("Choose a role."))
                .andExpect(jsonPath("$.fieldErrors.language").value("Choose a language."));
        assertThat(accounts.count()).isZero();
    }

    @Test
    void managersOnlyCreateStaffAccounts() throws Exception {
        create(details("Casey Client", "casey@example.test", "CLIENT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.role").value("Choose Employee or Manager."));
        assertThat(accounts.count()).isZero();
    }

    // Access

    @Test
    void onlyManagersManageAccounts() throws Exception {
        mockMvc.perform(get("/api/accounts")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/accounts").with(signedInAs("auth0|employee", "EMPLOYEE")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/accounts").with(signedInAs("auth0|client")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/accounts").with(signedInAs("auth0|employee", "EMPLOYEE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(details("Sam Roy", "sam@sunlife.test", "MANAGER")))
                .andExpect(status().isForbidden());
        assertThat(accounts.count()).isZero();
    }
}
