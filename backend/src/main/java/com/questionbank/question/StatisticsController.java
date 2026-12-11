package com.questionbank.question;

import com.questionbank.common.ApiResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test-offline")
@PreAuthorize("hasRole('ADMIN')")
class StatisticsController {
    private final QuestionStatistics statistics;

    StatisticsController(QuestionStatistics statistics) {
        this.statistics = statistics;
    }

    @GetMapping("/api/statistics")
    ApiResponse<QuestionStatistics.Statistics> statistics() {
        return ApiResponse.success(statistics.statistics());
    }
}
