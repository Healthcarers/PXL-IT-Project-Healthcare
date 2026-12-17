package be.pxl.healthcareapi.vitals.controller;

import be.pxl.healthcareapi.authentication.config.SecurityConfig;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RhythmController.class)
@Import(SecurityConfig.class)
class RhythmControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private JwtRequestPostProcessor auth(String role) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void listRequiresLectorRole() throws Exception {
        mockMvc.perform(get("/api/rhythms"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/rhythms").with(auth("CURSIST")))
                .andExpect(status().isForbidden());
    }

    @Test
    void listReturnsAllRhythmsForLector() throws Exception {
        var result = mockMvc.perform(get("/api/rhythms").with(auth("LECTOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(RhythmType.values().length));

        RhythmType[] values = RhythmType.values();
        for (int i = 0; i < values.length; i++) {
            var range = values[i].heartRate();
            result.andExpect(jsonPath("$[" + i + "].type").value(values[i].name()))
                    .andExpect(jsonPath("$[" + i + "].min").value(range.min()))
                    .andExpect(jsonPath("$[" + i + "].defaultBpm").value(range.defaultBpm()))
                    .andExpect(jsonPath("$[" + i + "].max").value(range.max()));
        }
    }
}
