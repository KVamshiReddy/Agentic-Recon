package com.agenticrecon;

import com.agenticrecon.profile.ReconciliationProfile;
import com.agenticrecon.reconciliation.ReconciliationWorker;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A run whose reconciliation step fails must be recorded as FAILED, must save
 * no breaks, and must not block the next run for the same date.
 */
@SpringBootTest(properties = "test.database=failure-test")
@Import(TestcontainersConfiguration.class)
class RunFailureTest extends ApiTestSupport {

    @MockitoSpyBean
    private ReconciliationWorker worker;

    @Test
    void failedRunIsRecordedAndLeavesNoPartialBreaks() throws Exception {
        String date = "2026-11-02";
        trade(date, "AAPL", "1.00000000");
        generateSettlement(date, "critical=1");

        doThrow(new IllegalStateException("simulated database outage"))
                .when(worker).reconcile(anyString(), any(LocalDate.class), any(ReconciliationProfile.class));

        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value(containsString("See the application log")));

        mvc.perform(get("/api/runs?tradeDate=" + date))
                .andExpect(jsonPath("$.content[0].status").value("FAILED"))
                .andExpect(jsonPath("$.content[0].failureReason").value(containsString("simulated database outage")));

        mvc.perform(get("/api/breaks?tradeDate=" + date))
                .andExpect(jsonPath("$.page.totalElements").value(0));

        doCallRealMethod().when(worker).reconcile(anyString(), any(LocalDate.class), any(ReconciliationProfile.class));

        mvc.perform(post("/api/runs?tradeDate=" + date))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.criticalBreaks").value(1));
    }

}
