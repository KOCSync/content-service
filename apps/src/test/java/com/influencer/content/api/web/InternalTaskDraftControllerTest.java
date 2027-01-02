package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/internal/tasks/{taskId}/drafts/exists — campaign-service hỏi trước khi xoá task quá hạn chưa bắt đầu. */
@WebMvcTest(controllers = InternalTaskDraftController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
@TestPropertySource(properties = "app.internal.secret=unit-test-only-internal")
class InternalTaskDraftControllerTest {

    private static final String SECRET = "unit-test-only-internal";
    private static final UUID TASK = UUID.randomUUID();
    private static final String URL = "/api/v1/internal/tasks/{taskId}/drafts/exists";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private DraftRepositoryPort drafts;

    @Test
    void coBanNhap_traTrue() throws Exception {
        when(drafts.existsByTaskId(TASK)).thenReturn(true);

        mvc.perform(get(URL, TASK).header("X-Internal-Secret", SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(true));
    }

    @Test
    void chuaCoBanNhap_traFalse_secretQuaAuthorizationCungDuoc() throws Exception {
        when(drafts.existsByTaskId(TASK)).thenReturn(false);

        mvc.perform(get(URL, TASK).header(HttpHeaders.AUTHORIZATION, SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(false));
    }

    @Test
    void thieuHoacSaiSecret_403_khongDocDb() throws Exception {
        mvc.perform(get(URL, TASK)).andExpect(status().isForbidden());
        mvc.perform(get(URL, TASK).header("X-Internal-Secret", "wrong")).andExpect(status().isForbidden());
        mvc.perform(get(URL, TASK).header("X-Internal-Secret", " ")).andExpect(status().isForbidden());
        verify(drafts, never()).existsByTaskId(any());
    }

    @Test
    void taskIdKhongPhaiUuid_400() throws Exception {
        mvc.perform(get(URL, "abc").header("X-Internal-Secret", SECRET)).andExpect(status().isBadRequest());
    }
}
