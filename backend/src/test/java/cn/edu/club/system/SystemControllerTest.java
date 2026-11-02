package cn.edu.club.system;

import cn.edu.club.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

@WebMvcTest(SystemController.class)
@Import(SecurityConfig.class)
class SystemControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean DatabaseHealth database;

    @Test
    void healthReportsTheDatabaseResultWithoutExposingConnectionDetails() throws Exception {
        when(database.isAvailable()).thenReturn(true);
        mvc.perform(get("/api/system/health")).andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", true));
        when(database.isAvailable()).thenReturn(false);
        mvc.perform(get("/api/system/health")).andExpect(status().isServiceUnavailable())
                .andExpect(content().json("{\"status\":\"DOWN\"}", true));
    }

    @Test
    void businessRoutesRequireAuthenticationEvenBeforeTheirControllersExist() throws Exception {
        mvc.perform(get("/api/activities")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
    }

    @Test
    void sessionAuthenticatedWritesStillRequireCsrfProtection() throws Exception {
        mvc.perform(post("/api/activities").with(user("student")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }
}
