package com.influencer.content.api.web.dto;

import com.influencer.content.core.application.port.in.ManagePostUseCase;

/** BIZ-5 — kết quả final-verify một campaign. */
public record FinalVerifyResponse(int checked, int passed, int failed, int skipped) {

    public static FinalVerifyResponse from(ManagePostUseCase.FinalVerifyResult result) {
        return new FinalVerifyResponse(
                result.checked(), result.passed(), result.failed(), result.skipped());
    }
}
