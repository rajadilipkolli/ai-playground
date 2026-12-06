package com.learning.ai.llmragwithspringai.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TestController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void unsupportedContentTypeIncludesSupportedTypesAndProblemDetail() throws Exception {
        var response = mvc.perform(
                        post("/supported").contentType(MediaType.TEXT_PLAIN).content("test"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.detail").value("Content-Type 'text/plain' is not supported."))
                .andExpect(jsonPath("$.instance").value("/supported"))
                .andReturn()
                .getResponse();

        assertThat(MediaType.parseMediaTypes(response.getHeader(HttpHeaders.ACCEPT)))
                .containsExactlyInAnyOrder(MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML);
    }

    @Test
    void emptySupportedTypesOmitAcceptHeader() throws Exception {
        mvc.perform(post("/empty"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.ACCEPT))
                .andExpect(jsonPath("$.title").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.detail").value("Content-Type 'null' is not supported."))
                .andExpect(jsonPath("$.instance").value("/empty"));
    }

    @RestController
    static class TestController {
        @PostMapping(
                value = "/supported",
                consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
        void supported() {}

        @PostMapping("/empty")
        void empty() throws HttpMediaTypeNotSupportedException {
            throw new HttpMediaTypeNotSupportedException("Unsupported media type");
        }
    }
}
