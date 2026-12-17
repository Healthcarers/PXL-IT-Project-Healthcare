package be.pxl.healthcareapi.admin.controller;

import be.pxl.healthcareapi.admin.controller.AdminController;
import be.pxl.healthcareapi.authentication.config.SecurityConfig;
import be.pxl.healthcareapi.authentication.domein.Person;
import be.pxl.healthcareapi.authentication.domein.Role;
import be.pxl.healthcareapi.authentication.dto.PersonIdRequest;
import be.pxl.healthcareapi.authentication.repository.AccessTokenRepository;
import be.pxl.healthcareapi.authentication.repository.PersonRepository;
import be.pxl.healthcareapi.authentication.repository.RefreshTokenRepository;
import be.pxl.healthcareapi.admin.services.AdminService;
import be.pxl.healthcareapi.authentication.services.PersonLookup;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.oauth2.jwt.Jwt.withTokenValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminController.class)
@Import({SecurityConfig.class, AdminService.class})
class AdminControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PersonRepository personRepo;

    @MockitoBean
    private RefreshTokenRepository refreshTokenRepo;

    @MockitoBean
    private AccessTokenRepository accessTokenRepo;

    @MockitoBean
    private PersonLookup personService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void getStats_ShouldReturnStatsForAdminRole() throws Exception {
        String token = "admin-token";
        when(jwtDecoder.decode(token)).thenReturn(withTokenValue(token)
                .header("alg", "HS256")
                .subject("admin-id")
                .claim("role", "ADMIN")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(900))
                .build());
        when(personRepo.count()).thenReturn(12L);
        when(personRepo.countByRole(Role.LECTOR)).thenReturn(2L);
        when(personRepo.countByRole(Role.CURSIST)).thenReturn(9L);

        mockMvc.perform(get("/api/admin/stats")
                        .cookie(new Cookie("access_token", token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAccounts").value(12))
                .andExpect(jsonPath("$.lectoren").value(2))
                .andExpect(jsonPath("$.cursisten").value(9));
    }

    @Test
    void getStats_ShouldReturnForbiddenForNonAdminRole() throws Exception {
        String token = "cursist-token";
        when(jwtDecoder.decode(token)).thenReturn(withTokenValue(token)
                .header("alg", "HS256")
                .subject("cursist-id")
                .claim("role", "CURSIST")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(900))
                .build());

        mockMvc.perform(get("/api/admin/stats")
                        .cookie(new Cookie("access_token", token)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(personRepo);
    }

    @Test
    void getStats_ShouldReturnUnauthorizedWithoutCookie() throws Exception {
        mockMvc.perform(get("/api/admin/stats"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(personRepo);
    }

    @Test
    void getAccounts_ShouldReturnAccountDetailsForAdminRole() throws Exception {
        String token = "admin-token";
        UUID accountId = UUID.randomUUID();
        Person person = mock(Person.class);
        when(person.getId()).thenReturn(accountId);
        when(person.getFirstname()).thenReturn("Ada");
        when(person.getLastname()).thenReturn("Lovelace");
        when(person.getEmail()).thenReturn("ada@example.com");
        when(person.getRole()).thenReturn(Role.LECTOR);
        when(person.getCreatedAt()).thenReturn(LocalDate.of(2025, 1, 2));
        when(personRepo.findAll()).thenReturn(List.of(person));
        when(jwtDecoder.decode(token)).thenReturn(withTokenValue(token)
                .header("alg", "HS256")
                .subject("admin-id")
                .claim("role", "ADMIN")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(900))
                .build());

        mockMvc.perform(get("/api/admin/accounts")
                        .cookie(new Cookie("access_token", token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(accountId.toString()))
                .andExpect(jsonPath("$[0].firstname").value("Ada"))
                .andExpect(jsonPath("$[0].lastname").value("Lovelace"))
                .andExpect(jsonPath("$[0].email").value("ada@example.com"))
                .andExpect(jsonPath("$[0].role").value("LECTOR"))
                .andExpect(jsonPath("$[0].createdAt").value("2025-01-02"));
    }

    @Test
    void getAccounts_ShouldFilterBySearchAndRoleQueryParams() throws Exception {
        String token = "admin-token";
        UUID lectorId = UUID.randomUUID();
        Person lector = mock(Person.class);
        lenient().when(lector.getId()).thenReturn(lectorId);
        lenient().when(lector.getFirstname()).thenReturn("Ada");
        lenient().when(lector.getLastname()).thenReturn("Lovelace");
        lenient().when(lector.getEmail()).thenReturn("ada@example.com");
        lenient().when(lector.getRole()).thenReturn(Role.LECTOR);
        lenient().when(lector.getCreatedAt()).thenReturn(LocalDate.of(2025, 1, 2));

        Person cursist = mock(Person.class);
        lenient().when(cursist.getId()).thenReturn(UUID.randomUUID());
        lenient().when(cursist.getFirstname()).thenReturn("Ada");
        lenient().when(cursist.getLastname()).thenReturn("Student");
        lenient().when(cursist.getEmail()).thenReturn("student@example.com");
        lenient().when(cursist.getRole()).thenReturn(Role.CURSIST);
        lenient().when(cursist.getCreatedAt()).thenReturn(LocalDate.of(2025, 1, 3));

        when(personRepo.findAll()).thenReturn(List.of(lector, cursist));
        when(jwtDecoder.decode(token)).thenReturn(withTokenValue(token)
                .header("alg", "HS256")
                .subject("admin-id")
                .claim("role", "ADMIN")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(900))
                .build());

        mockMvc.perform(get("/api/admin/accounts")
                        .param("search", "lovelace")
                        .param("role", "LECTOR")
                        .cookie(new Cookie("access_token", token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(lectorId.toString()));

        mockMvc.perform(get("/api/admin/accounts")
                        .param("search", "onbekend")
                        .cookie(new Cookie("access_token", token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void changePersonRole_ShouldAcceptUuidRequestBodyForAdminRole() throws Exception {
        String token = "admin-token";
        PersonIdRequest request = new PersonIdRequest(UUID.randomUUID().toString());
        Person person = mock(Person.class);
        when(personService.getPersonByUUID(request)).thenReturn(person);
        when(person.getRole()).thenReturn(Role.LECTOR);
        when(jwtDecoder.decode(token)).thenReturn(withTokenValue(token)
                .header("alg", "HS256")
                .subject("admin-id")
                .claim("role", "ADMIN")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(900))
                .build());

        mockMvc.perform(patch("/api/admin/changeRole")
                        .cookie(new Cookie("access_token", token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"uuid\":\"" + request.uuid() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));

        verify(personService).getPersonByUUID(request);
        verify(person).changeRole(Role.CURSIST);
        verify(personRepo).save(person);
    }

    @Test
    void deletePerson_ShouldDeleteAccountForAdminRole() throws Exception {
        String token = "admin-token";
        PersonIdRequest request = new PersonIdRequest(UUID.randomUUID().toString());
        Person person = mock(Person.class);
        when(personService.getPersonByUUID(request)).thenReturn(person);
        when(person.getRole()).thenReturn(Role.CURSIST);
        when(jwtDecoder.decode(token)).thenReturn(withTokenValue(token)
                .header("alg", "HS256")
                .subject("admin-id")
                .claim("role", "ADMIN")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(900))
                .build());

        mockMvc.perform(delete("/api/admin/delete")
                        .cookie(new Cookie("access_token", token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"uuid\":\"" + request.uuid() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));

        verify(personService).getPersonByUUID(request);
        var deletionOrder = inOrder(refreshTokenRepo, personRepo);
        deletionOrder.verify(refreshTokenRepo).deleteAllByPerson(person);
        deletionOrder.verify(personRepo).delete(person);
    }

    @Test
    void deletePerson_ShouldReturnForbiddenForNonAdminRole() throws Exception {
        String token = "cursist-token";
        when(jwtDecoder.decode(token)).thenReturn(withTokenValue(token)
                .header("alg", "HS256")
                .subject("cursist-id")
                .claim("role", "CURSIST")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(900))
                .build());

        mockMvc.perform(delete("/api/admin/delete")
                        .cookie(new Cookie("access_token", token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"uuid\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(personRepo, refreshTokenRepo, personService);
    }
}
