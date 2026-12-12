package com.questionbank.question;

import java.util.List;

import com.questionbank.common.ApiResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!test-offline")
@RequestMapping("/api/question-bank")
class QuestionBankController {
    private final QuestionBank bank;

    private final Drafts drafts;

    QuestionBankController(QuestionBank bank, Drafts drafts) {
        this.bank = bank;
        this.drafts = drafts;
    }

    @GetMapping
    ApiResponse<QuestionBank.Results> search(@ModelAttribute QuestionBank.Filter filter) {
        return ApiResponse.success(bank.search(filter));
    }

    @GetMapping("/{id}")
    ApiResponse<QuestionBank.Published> detail(@PathVariable long id) {
        return ApiResponse.success(bank.published(id));
    }

    @GetMapping("/classification-paths")
    ApiResponse<List<List<QuestionBank.FilterOption>>> classificationPaths() {
        return ApiResponse.success(bank.classificationPaths());
    }

    @GetMapping("/lookups")
    ApiResponse<Drafts.Lookups> lookups() {
        return ApiResponse.success(drafts.lookups());
    }
}
