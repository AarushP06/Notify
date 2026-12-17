package com.notify.report;

import com.notify.security.SecurityConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(SearchReportController.class)
@Import(SecurityConfiguration.class)
class SearchReportControllerTests {
    @Autowired MockMvc mvc;
    @MockitoBean SearchReportService service;

    @Test void missingAndMalformedDatesNeverInvokeTheReportService() throws Exception {
        for (String query : new String[]{"", "startDate=2026-12-11", "endDate=2026-12-11",
                "startDate=garbage&endDate=2026-12-11", "startDate=2026-02-30&endDate=2026-12-11"}) {
            mvc.perform(get("/api/reports/search?" + query).with(user("employee").roles("EMPLOYEE")))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test void databaseFailureUsesSanitizedProblemDetail() throws Exception {
        when(service.generate(any(), any(), any())).thenThrow(new DataAccessResourceFailureException("secret database details"));
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11")
                        .with(user("employee").roles("EMPLOYEE")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.detail").value("Unable to generate the report."))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @Test void rangeAndResourceErrorsUseProblemDetail() throws Exception {
        when(service.generate(any(), any(), any())).thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid range"))
                .thenThrow(new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Choose a shorter date range"));
        mvc.perform(get("/api/reports/search?startDate=2026-12-12&endDate=2026-12-11")
                        .with(user("employee").roles("EMPLOYEE")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Invalid range"));
        mvc.perform(get("/api/reports/search?startDate=2026-12-11&endDate=2026-12-11")
                        .with(user("employee").roles("EMPLOYEE")))
                .andExpect(status().is(422));
    }
}
