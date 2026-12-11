package com.questionbank;

import com.questionbank.common.ApiResponse;
import com.questionbank.common.GlobalExceptionHandler;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ApiResponseTests {

    interface EchoService {
        String echo(String value);
    }

    record EchoRequest(@NotBlank String value) {
    }

    @RestController
    record TestController(EchoService service) {

        @PostMapping("/echo")
        ApiResponse<String> echo(@Valid @RequestBody EchoRequest request) {
            return ApiResponse.success(service.echo(request.value()));
        }
    }

    @Mock
    EchoService service;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new TestController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void returnsUnifiedSuccessResponse() throws Exception {
        when(service.echo("hello")).thenReturn("hello");
        mvc.perform(post("/echo").contentType(MediaType.APPLICATION_JSON).content("""
                {"value":"hello"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.message").value("Success"))
                .andExpect(jsonPath("$.data").value("hello"));
    }

    @Test
    void returnsUnifiedValidationError() throws Exception {
        mvc.perform(post("/echo").contentType(MediaType.APPLICATION_JSON).content("""
                {"value":" "}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.data[0].field").value("value"));
        verifyNoInteractions(service);
    }

    @Test
    void handlesMalformedJson() throws Exception {
        mvc.perform(post("/echo").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HTTP_400"));
        verifyNoInteractions(service);
    }

    @Test
    void doesNotExposeInternalExceptionDetails() throws Exception {
        when(service.echo("hello")).thenThrow(new IllegalStateException("internal detail"));
        mvc.perform(post("/echo").contentType(MediaType.APPLICATION_JSON).content("""
                {"value":"hello"}
                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("HTTP_500"))
                .andExpect(jsonPath("$.message").value("Internal Server Error"));
    }
}
