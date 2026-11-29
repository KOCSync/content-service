package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ReplaceDraftFileUseCase;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = DraftFileController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class DraftFileControllerTest {

    private static final UUID DRAFT = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final UUID FILE = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeUseCase useCase;

    @TestConfiguration
    static class Config {
        @Bean
        FakeUseCase fakeReplaceUseCase() {
            return new FakeUseCase();
        }
    }

    static final class FakeUseCase implements ReplaceDraftFileUseCase {
        UUID user;
        UUID file;
        RuntimeException error;

        @Override
        public ContentDraft replaceFile(UUID callerUserId, UUID draftId, UUID newFileId) {
            user = callerUserId;
            file = newFileId;
            if (error != null) {
                throw error;
            }
            ContentDraft d = ContentDraft.restore(draftId, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID(), 2, "https://new", DraftStatus.SUBMITTED, Instant.now(), null, 0);
            d.referenceUpload(newFileId);
            return d;
        }
    }

    @Test
    void kocReplacesFile() throws Exception {
        mockMvc.perform(put("/api/v1/content-drafts/{id}/file", DRAFT).with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + FILE + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(DRAFT.toString()))
                .andExpect(jsonPath("$.version").value(2));
        assertThat(useCase.user).isEqualTo(TestTokens.USER_ID);
        assertThat(useCase.file).isEqualTo(FILE);
    }

    @Test
    void businessForbiddenMissingFileIdAndReviewedDraftConflict() throws Exception {
        mockMvc.perform(put("/api/v1/content-drafts/{id}/file", DRAFT)
                        .with(TestTokens.business(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + FILE + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/content-drafts/{id}/file", DRAFT).with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        useCase.error = new ConflictException("Chỉ thay tệp được khi bản nháp đang chờ duyệt");
        mockMvc.perform(put("/api/v1/content-drafts/{id}/file", DRAFT).with(TestTokens.koc())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + FILE + "\"}"))
                .andExpect(status().isConflict());
        useCase.error = null;
    }
}
