package com.notify.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class ClientRegistrationServiceTests {

    private final ClientAccountRepository repository = mock(ClientAccountRepository.class);
    private final IdentityProvider identityProvider = mock(IdentityProvider.class);
    private final ClientRegistrationService service = new ClientRegistrationService(repository, identityProvider);

    @Test
    void failedSaveLogsTheOrphanedAuth0UserForCleanup(CapturedOutput output) {
        when(identityProvider.createUser(any(), any(), any(), any())).thenReturn("auth0|orphan-123");
        when(repository.saveAndFlush(any())).thenThrow(new DataAccessResourceFailureException("database down"));
        String generated = "Aa1" + java.util.UUID.randomUUID();
        var request = new ClientRegistrationRequest("Alex", "Tremblay", "alex@example.test", generated, "");

        assertThatThrownBy(() -> service.register(request)).isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(output).contains("Orphaned Auth0 user auth0|orphan-123");
        assertThat(output.getAll().contains(generated)).as("password must not be logged").isFalse();
        assertThat(output).doesNotContain("alex@example.test");
    }
}
