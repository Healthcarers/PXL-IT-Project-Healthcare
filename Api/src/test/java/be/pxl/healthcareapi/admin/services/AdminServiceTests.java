package be.pxl.healthcareapi.admin.services;

import be.pxl.healthcareapi.admin.services.AdminService;
import be.pxl.healthcareapi.authentication.domein.Person;
import be.pxl.healthcareapi.authentication.domein.Role;
import be.pxl.healthcareapi.admin.dto.AdminAccountResponse;
import be.pxl.healthcareapi.admin.dto.AdminStatsResponse;
import be.pxl.healthcareapi.authentication.dto.PersonIdRequest;
import be.pxl.healthcareapi.exception.BadRequestException;
import be.pxl.healthcareapi.authentication.repository.AccessTokenRepository;
import be.pxl.healthcareapi.authentication.repository.PersonRepository;
import be.pxl.healthcareapi.authentication.repository.RefreshTokenRepository;
import be.pxl.healthcareapi.authentication.services.PersonLookup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;
import java.time.LocalDate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTests {

    @Mock
    private PersonRepository personRepo;

    @Mock
    private RefreshTokenRepository refreshTokenRepo;

    @Mock
    private AccessTokenRepository accessTokenRepo;

    @Mock
    private PersonLookup personService;

    @InjectMocks
    private AdminService adminService;

    @Test
    void getStats_ShouldReturnLiveCountsFromPersonRepo() {
        when(personRepo.count()).thenReturn(15L);
        when(personRepo.countByRole(Role.LECTOR)).thenReturn(3L);
        when(personRepo.countByRole(Role.CURSIST)).thenReturn(11L);

        AdminStatsResponse result = adminService.getStats();

        assertEquals(15L, result.totalAccounts());
        assertEquals(3L, result.lectoren());
        assertEquals(11L, result.cursisten());
    }

    @Test
    void getAccounts_ShouldReturnAccountDetailsWithoutPasswords() {
        UUID id = UUID.randomUUID();
        Person person = mock(Person.class);
        when(person.getId()).thenReturn(id);
        when(person.getFirstname()).thenReturn("Ada");
        when(person.getLastname()).thenReturn("Lovelace");
        when(person.getEmail()).thenReturn("ada@example.com");
        when(person.getRole()).thenReturn(Role.LECTOR);
        when(person.getCreatedAt()).thenReturn(LocalDate.of(2025, 1, 2));
        when(personRepo.findAll()).thenReturn(List.of(person));

        List<AdminAccountResponse> result = adminService.getAccounts();

        assertEquals(
                List.of(new AdminAccountResponse(
                        id,
                        "Ada",
                        "Lovelace",
                        "ada@example.com",
                        Role.LECTOR,
                        LocalDate.of(2025, 1, 2)
                )),
                result
        );
    }

    @Test
    void getAccounts_ShouldFilterBySearchAndRoleCaseInsensitively() {
        Person lector = mockPerson(UUID.randomUUID(), "Inge", "Maes", "Inge.Maes@pxl.be", Role.LECTOR);
        Person cursist = mockPerson(UUID.randomUUID(), "Test", "User", "test.user@student.pxl.be", Role.CURSIST);
        Person admin = mockPerson(UUID.randomUUID(), "Admin", "PXL", "admin@pxl.be", Role.ADMIN);
        when(personRepo.findAll()).thenReturn(List.of(lector, cursist, admin));

        assertEquals(1, adminService.getAccounts("inge maes", null).size());
        assertEquals("Inge", adminService.getAccounts("inge maes", null).get(0).firstname());

        assertEquals(1, adminService.getAccounts("student.pxl", Role.CURSIST).size());
        assertEquals("Test", adminService.getAccounts("student.pxl", Role.CURSIST).get(0).firstname());

        assertEquals(0, adminService.getAccounts("student.pxl", Role.LECTOR).size());
        assertEquals(0, adminService.getAccounts(null, Role.ADMIN).size());
    }

    private static Person mockPerson(UUID id, String first, String last, String email, Role role) {
        Person person = mock(Person.class);
        lenient().when(person.getId()).thenReturn(id);
        lenient().when(person.getFirstname()).thenReturn(first);
        lenient().when(person.getLastname()).thenReturn(last);
        lenient().when(person.getEmail()).thenReturn(email);
        lenient().when(person.getRole()).thenReturn(role);
        lenient().when(person.getCreatedAt()).thenReturn(LocalDate.of(2025, 1, 2));
        return person;
    }

    static Stream<Arguments> roleProvider() {
        return Stream.of(
                Arguments.of(Role.CURSIST, Role.LECTOR),
                Arguments.of(Role.LECTOR, Role.CURSIST)
        );
    }

    @ParameterizedTest
    @MethodSource("roleProvider")
    void setPersonRole_ShouldChangeRoleCorrect(Role role, Role changedRole) {
        PersonIdRequest request = new PersonIdRequest(UUID.randomUUID().toString());
        Person person = mock(Person.class);
        when(personService.getPersonByUUID(request)).thenReturn(person);
        when(person.getRole()).thenReturn(role);

        adminService.setPersonRole(request);

        verify(person).changeRole(changedRole);
        verify(personRepo).save(person);
    }

    @Test
    void deletePerson_ShouldDeleteNonAdminAccount() {
        PersonIdRequest request = new PersonIdRequest(UUID.randomUUID().toString());
        Person person = mock(Person.class);
        when(personService.getPersonByUUID(request)).thenReturn(person);
        when(person.getRole()).thenReturn(Role.CURSIST);

        adminService.deletePerson(request);

        var deletionOrder = inOrder(refreshTokenRepo, accessTokenRepo, personRepo);
        deletionOrder.verify(refreshTokenRepo).deleteAllByPerson(person);
        deletionOrder.verify(accessTokenRepo).deleteAllByPerson(person);
        deletionOrder.verify(personRepo).delete(person);
    }

    @Test
    void deletePerson_ShouldRejectAdminAccount() {
        PersonIdRequest request = new PersonIdRequest(UUID.randomUUID().toString());
        Person person = mock(Person.class);
        when(personService.getPersonByUUID(request)).thenReturn(person);
        when(person.getRole()).thenReturn(Role.ADMIN);

        assertThrows(BadRequestException.class, () -> adminService.deletePerson(request));

        org.mockito.Mockito.verifyNoInteractions(personRepo);
    }
}
