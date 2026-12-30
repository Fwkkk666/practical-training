package edu.neu.portfolio.orders;

import edu.neu.portfolio.http.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderExceptionHandlerTest {

    @Test
    void keepsTheSharedErrorEnvelopeAndRequestIdForBusinessErrors() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new OrderExceptionHandler())
                .addFilters(new RequestIdFilter())
                .build();

        mvc.perform(get("/rule"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUITABILITY_BLOCKED"))
                .andExpect(jsonPath("$.message").value("暂不满足签约条件"))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andExpect(header().string("X-Request-Id", not(emptyOrNullString())));
    }

    @RestController
    static class FailingController {
        @GetMapping("/rule")
        void rule() {
            throw OrderRuleException.conflict("SUITABILITY_BLOCKED", "暂不满足签约条件");
        }
    }
}
