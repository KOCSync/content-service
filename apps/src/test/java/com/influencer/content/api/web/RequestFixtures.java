package com.influencer.content.api.web;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tiện ích chung cho các test dữ liệu request đầu vào (*RequestValidationTest):
 * UUID cố định, body JSON, matcher cho body lỗi {code, status, errors} của GlobalExceptionHandler.
 */
final class RequestFixtures {

    static final UUID BIZ = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    static final UUID CAMPAIGN = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    static final UUID KOC = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    static final UUID ID = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

    /** Các biến thể UUID sai định dạng dùng cho path/query/body. */
    static final String[] BAD_UUIDS = {"abc", "123", "00000000-0000-0000-0000", "zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz"};

    private RequestFixtures() {
    }

    static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    static String chars(int length) {
        return "a".repeat(length);
    }

    /** 400 do @Valid (REQ_001) — kèm field lỗi trong errors. */
    static ResultMatcher[] invalidField(String field) {
        return new ResultMatcher[]{status().isBadRequest(), jsonPath("$.code").value("REQ_001"),
                jsonPath("$.errors." + field).exists()};
    }

    /** 400 do request không đọc được: JSON hỏng / sai kiểu / UUID sai / thiếu param (REQ_002). */
    static ResultMatcher[] malformed() {
        return new ResultMatcher[]{status().isBadRequest(), jsonPath("$.code").value("REQ_002")};
    }

    /** 400 do use case ném BadRequestException (REQ_003). */
    static ResultMatcher[] domainBadRequest() {
        return new ResultMatcher[]{status().isBadRequest(), jsonPath("$.code").value("REQ_003")};
    }

    static ResultMatcher[] forbidden() {
        return new ResultMatcher[]{status().isForbidden(), jsonPath("$.code").value("CNT_002")};
    }

    static ResultMatcher[] notFound() {
        return new ResultMatcher[]{status().isNotFound(), jsonPath("$.code").value("CNT_001")};
    }

    static ResultMatcher[] conflict() {
        return new ResultMatcher[]{status().isConflict(), jsonPath("$.code").value("CNT_003")};
    }
}
